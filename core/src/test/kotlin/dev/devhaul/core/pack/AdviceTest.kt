package dev.devhaul.core.pack

import dev.devhaul.core.git.FakeRepository
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Duration
import java.time.Instant
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.name
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AdviceTest {
    @TempDir
    lateinit var root: Path

    private val projects by lazy { root.resolve("projects").createDirectories() }

    /** 커밋을 모두 푸시한 저장소. 원격 주소만 네트워크로 바꾼다 */
    private fun pushed(name: String) = FakeRepository.create(root, "projects/$name").apply {
        commit("하나")
        addRemote(name)
        git("push", "--quiet", name, "main")
        git("remote", "set-url", name, "https://example.com/$name.git")
    }

    private fun withoutGit(name: String, age: Duration) {
        val file = projects.resolve(name).createDirectories().resolve("package.json")
        file.writeText("{}")
        file.setLastModifiedTime(FileTime.from(Instant.now() - age))
    }

    private fun advice(now: Instant = Instant.now()) = advise(planPack(projects), now)
    private fun Advice.places() = projects.associate { it.path.name to it.place }
    private fun Advice.names(amount: Amount) = leaving(amount).map { it.path.name }

    private val later = Instant.now() + Duration.ofDays(31)

    @Test
    fun `원격에 모두 있는 저장소만 다시 받을 수 있다고 한다`() {
        pushed("clean")
        pushed("env").path.resolve(".env").writeText("A=fake")
        pushed("unpushed").commit("둘")
        pushed("changed").path.resolve("a.txt").writeText("")
        pushed("tagged").apply {
            git("switch", "--quiet", "--detach")
            commit("태그에만 있음")
            git("tag", "v1")
            git("switch", "--quiet", "main")
        }
        pushed("stashed").apply {
            path.resolve("a.txt").writeText("")
            git("stash", "push", "--quiet", "--include-untracked")
        }
        FakeRepository.create(root, "projects/folder").commit("하나").addRemote("folder").git("push", "--quiet", "folder", "main")
        FakeRepository.create(root, "projects/local").commit("하나")
        FakeRepository.create(root, "projects/empty")
        withoutGit("plain", Duration.ZERO)
        val expected = mapOf(
            "clean" to Whereabouts.ON_REMOTE,
            "env" to Whereabouts.PARTLY_HERE,
            "unpushed" to Whereabouts.PARTLY_HERE,
            "changed" to Whereabouts.PARTLY_HERE,
            "tagged" to Whereabouts.PARTLY_HERE,
            "stashed" to Whereabouts.PARTLY_HERE,
            "folder" to Whereabouts.ONLY_HERE,
            "local" to Whereabouts.ONLY_HERE,
            "empty" to Whereabouts.ONLY_HERE,
            "plain" to Whereabouts.ONLY_HERE,
        )
        assertEquals(expected.toSortedMap(), advice().places().toSortedMap())
        // Git 에 있지만 이 컴퓨터에만 있는 것은 오래됐어도 두고 가라고 하지 않는다
        assertEquals(listOf("clean"), advice(later).names(Amount.SAFE))
        assertEquals(listOf("clean", "plain"), advice(later).names(Amount.LIGHT))
        assertTrue(advice(later).names(Amount.ALL).isEmpty())
    }

    @Test
    fun `최근에 작업한 것은 두고 가라고 하지 않는다`() {
        pushed("clean")
        withoutGit("old", Duration.ofDays(31))
        withoutGit("new", Duration.ofDays(6))
        // 파일 하나라도 최근에 바뀌었으면 작업 중인 것이다
        withoutGit("mixed", Duration.ofDays(90))
        projects.resolve("mixed/new.txt").writeText("")
        assertTrue(advice().names(Amount.SAFE).isEmpty())
        assertEquals(listOf("old"), advice().names(Amount.LIGHT))
    }

    private fun mark(days: Long, evidence: Evidence, repository: Boolean = false, place: Whereabouts = Whereabouts.ONLY_HERE): Mark {
        val now = Instant.now()
        return Advice(emptyList(), now).mark(ProjectStatus(projects, repository, place, now - Duration.ofDays(days), evidence))
    }

    @Test
    fun `최근에 작업했거나 오래 만든 것은 필요하다고 한다`() {
        // 하루 만에 만든 긴 문서 하나라도 이번 주 것이면 필요하다
        assertEquals(Mark.NEEDED, mark(1, Evidence(lines = 1500, days = 1)))
        assertEquals(Mark.NEEDED, mark(200, Evidence(lines = 9000, days = 20)))
        assertEquals(Mark.NEEDED, mark(60, Evidence(lines = 1200, days = 3, readme = true), repository = true, place = Whereabouts.ON_REMOTE))
        // 필요해 보이면 원격에 있어도 두고 가라고 하지 않는다
        val now = Instant.now()
        val kept = ProjectStatus(projects, true, Whereabouts.ON_REMOTE, now - Duration.ofDays(60), Evidence(lines = 5000, days = 9))
        assertTrue(Amount.entries.all { Advice(listOf(kept), now).leaving(it).isEmpty() })
    }

    @Test
    fun `거의 비었거나 잠깐 만들고 오래 둔 것만 필요 없다고 한다`() {
        assertEquals(Mark.UNNEEDED, mark(10, Evidence(lines = 30, days = 1)))
        assertEquals(Mark.UNNEEDED, mark(60, Evidence(lines = 400, days = 2)))
        assertEquals(Mark.UNSURE, mark(20, Evidence(lines = 400, days = 2)))
        assertEquals(Mark.UNSURE, mark(60, Evidence(lines = 1800, days = 6)))
        assertEquals(Mark.UNSURE, mark(2, Evidence(lines = 30, days = 1)))
        // 코드가 없어도 문서나 그림이 많거나, 푸시하지 않은 것이 있거나, 조사하지 못했으면 모른다고 한다
        assertEquals(Mark.UNSURE, mark(60, Evidence(lines = 0, days = 0, other = 5_000_000)))
        assertEquals(Mark.UNSURE, mark(60, Evidence(lines = 30, days = 1), repository = true, place = Whereabouts.PARTLY_HERE))
        assertEquals(Mark.UNSURE, mark(60, Evidence(lines = 30, days = 1), place = Whereabouts.UNKNOWN))
    }

    @Test
    fun `도구가 만든 것을 빼고 근거를 모은다`() {
        withoutGit("shop", Duration.ofDays(3))
        val shop = projects.resolve("shop")
        fun file(name: String, text: String, age: Long = 0) = shop.resolve(name).createParentDirectories().apply {
            writeText(text)
            setLastModifiedTime(FileTime.from(Instant.now() - Duration.ofDays(age)))
        }
        file("src/App.kt", "class App\n\n  \nval 이름 = 1", age = 5)
        file("src/index.html", "<p>\r\n</p>\r\n")
        file("gradlew", "sh\n".repeat(200))
        file("dist/app.js", "x\n".repeat(500))
        file("lib/a.min.js", "x\n".repeat(500))
        file("src/._App.kt", "x\n".repeat(500))
        file("README.md", "가".repeat(400))
        file("Dockerfile", "FROM scratch")
        file(".env", "A=fake")
        val evidence = advice().projects.single().evidence!!
        assertEquals(Evidence(lines = 4, days = 2, other = evidence.other, readme = true, deployment = true, settings = true), evidence)
    }

    @Test
    fun `저장소에서는 내 커밋이 있는 날만 센다`() {
        val repository = pushed("team")
        repository.git("config", "user.email", "tester@example.com")
        assertEquals(1, advice().projects.single().evidence!!.days)
        repository.git("config", "user.email", "someone@example.com")
        repository.git("config", "user.name", "someone")
        assertEquals(0, advice().projects.single().evidence!!.days)
    }

    @Test
    fun `안쪽 저장소에만 있는 것도 본다`() {
        pushed("outer").apply { path.resolve(".git/info/exclude").writeText("inner/\n") }
        FakeRepository.create(root, "projects/outer/inner").commit("하나")
        assertEquals(Whereabouts.PARTLY_HERE, advice().places()["outer"])
    }

    @Test
    fun `읽지 못한 저장소는 두고 가라고 하지 않는다`() {
        projects.resolve("broken").createDirectories().resolve(".git").writeText("gitdir: 없는 폴더")
        assertEquals(Whereabouts.UNKNOWN, advice(later).places()["broken"])
        assertTrue(advice(later).names(Amount.LIGHT).isEmpty())
    }
}
