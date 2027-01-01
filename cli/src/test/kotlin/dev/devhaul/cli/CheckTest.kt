package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import dev.devhaul.core.check.Checkup
import dev.devhaul.core.check.DockerCheckup
import dev.devhaul.core.check.DockerFinding
import dev.devhaul.core.check.FailureReason
import dev.devhaul.core.check.Finding
import dev.devhaul.core.check.Problem
import dev.devhaul.core.git.FakeRepository
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.charset.Charset
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CheckTest {
    @TempDir
    lateinit var root: Path

    private val noDocker = DockerCheckup(installed = false, emptyList())

    private fun check(docker: DockerCheckup = noDocker, messages: Messages = Korean, vararg options: String) =
        Check(messages, Charsets.UTF_8) { docker }.test(listOf(root.resolve("projects").createDirectories().pathString) + options)

    @Test
    fun `잃는 것을 저장소 이름과 함께 보여 준다`() {
        FakeRepository.create(root, "projects/study-board").commit("하나")
        val result = check()
        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "● 위험 1   저장소 1개 조사")
        assertContains(result.stdout, "study-board\n  ● 원격 저장소 없음  커밋 1개")
        assertContains(result.stdout, "아직 조사하지 않는 것")
    }

    @Test
    fun `조사하지 못한 곳이 있으면 1 로 끝낸다`() {
        root.resolve("projects/broken").createDirectories().resolve(".git").writeText("gitdir: 없는 폴더")
        val result = check()
        assertEquals(1, result.statusCode)
        assertContains(result.stdout, "조사하지 못한 곳 1곳")
        assertContains(result.stdout, "  × broken  git 으로 이 저장소를 읽지 못함")
    }

    @Test
    fun `저장소가 없으면 안전하다고 하지 않는다`() {
        val result = check()
        assertEquals(1, result.statusCode)
        assertContains(result.stdout, "Git 저장소나 프로젝트를 찾지 못했다")
    }

    @Test
    fun `없는 폴더는 오류로 끝낸다`() {
        assertEquals(1, Check(English) { noDocker }.test(listOf(root.resolve("none").pathString)).statusCode)
    }

    @Test
    fun `Docker 결과를 함께 보여 준다`() {
        FakeRepository.create(root, "projects/study-board").commit("하나")
        val result = check(DockerCheckup(true, listOf(DockerFinding("shop-mysql", Problem.LocalDatabase("MySQL", running = true)))))
        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "● 위험 1   ○ 주의 1")
        assertContains(result.stdout, "Docker\n  ○ MySQL 데이터      shop-mysql  실행 중, 컨테이너 안에만 있음")
        assertContains(result.stdout, "덤프로 옮긴다")
    }

    @Test
    fun `Docker 를 조사하지 못했으면 알린다`() {
        FakeRepository.create(root, "projects/study-board")
        assertContains(check().stdout, "Docker 는 조사하지 않았다")
        val failed = check(DockerCheckup(true, listOf(DockerFinding(null, Problem.CheckFailed(FailureReason.DOCKER_FAILED, "cause")))))
        assertEquals(1, failed.statusCode)
        assertContains(failed.stdout, "  × Docker  조사하지 못함. Docker 를 켜고 다시 실행한다 (cause)")
    }

    private fun project(name: String) = root.resolve("projects/$name").createDirectories().apply { resolve("pom.xml").writeText("") }

    @Test
    fun `Git 에 없는 프로젝트는 상위 폴더별로 모은다`() {
        listOf("old/a", "old/b", "c").forEach(::project)
        assertContains(check().stdout, "Git 저장소가 아닌 프로젝트 (3)\n  ● c\n  ● old${File.separator}a\n  ● old${File.separator}b\n")
    }

    @Test
    fun `한 프로젝트의 문제는 심각한 것부터 한곳에 모은다`() {
        listOf("a", "b", "shop").forEach(::project)
        root.resolve("projects/shop/.env").writeText("")
        root.resolve("projects/shop/.env.local").writeText("")
        val screen = check().stdout
        assertContains(screen, "shop\n  ● Git 저장소가 아닌 프로젝트\n  ○ Git 에 없는 설정 파일       .env, .env.local\n")
        assertContains(screen, "Git 저장소가 아닌 프로젝트 (2)\n  ● a\n  ● b\n")
    }

    @Test
    fun `주의할 곳이 많으면 줄이고 위험한 것은 줄이지 않는다`() {
        val folders = List(12) { "p%02d".format(it) }
        val report = Report(
            root,
            Checkup(folders.map(root::resolve), emptyList(), folders.map { Finding(root.resolve(it), Problem.FolderRemote) }),
            noDocker,
        )
        val short = CheckScreen(Korean, report, all = false, Charsets.UTF_8).render()
        assertContains(short, "주의할 곳이 2곳 더 있다")
        assertFalse("p11" in short)
        assertContains(CheckScreen(Korean, report, all = true, Charsets.UTF_8).render(), "p11")

        val dangerous = Report(root, report.checkup.copy(findings = folders.map { Finding(root.resolve(it), Problem.Stash(1)) }), noDocker)
        assertContains(CheckScreen(Korean, dangerous, all = false, Charsets.UTF_8).render(), "p11")
    }

    @Test
    fun `조사하지 않은 폴더를 알린다`() {
        project("a")
        root.resolve("projects/Tool").createDirectories().resolve("unins000.exe").writeText("")
        assertContains(check().stdout, "설치된 프로그램은 조사하지 않았다: Tool.")
    }

    @Test
    fun `터미널에 없는 기호는 바꾼다`() {
        assertEquals("●", marksFor(Charset.forName("ms949")).danger)
        assertEquals("!", marksFor(Charset.forName("IBM437")).danger)
        assertEquals(7, cellWidth("한글 ab"))
        assertEquals("한", fit("한글", 3))
    }

    @Test
    fun `이름과 내용의 제어 문자를 바꾼다`() {
        val report = Report(root, Checkup(listOf(root), emptyList(), listOf(Finding(root, Problem.IgnoredFiles(listOf("a\u001b[2Jb"))))), noDocker)
        assertContains(CheckScreen(Korean, report, all = false, Charsets.UTF_8).render(), "a?[2Jb")
    }

    @Test
    fun `명령에 줄표를 붙이면 알아본다`() {
        assertEquals("check", commandWithDashes(arrayOf("--check"), listOf("check", "pack")))
        assertEquals(null, commandWithDashes(arrayOf("--help"), listOf("check")))
        assertEquals(null, commandWithDashes(arrayOf("check"), listOf("check")))
        assertEquals(null, commandWithDashes(emptyArray(), listOf("check")))
    }

    @Test
    fun `모은 이름이 길면 이름 사이에서 줄을 바꾼다`() {
        assertEquals(listOf("aaaa, bbbb,", "cccc"), wrap(listOf("aaaa", "bbbb", "cccc"), width = 12))
        assertEquals(listOf("long-name,", "b"), wrap(listOf("long-name", "b"), width = 5))
    }

    @Test
    fun `창이 좁으면 이름과 단어 사이에서 줄을 바꾼다`() {
        val names = List(12) { "project-%02d".format(it) }
        val shop = root.resolve("쇼핑")
        val report = Report(
            root,
            Checkup(
                listOf(shop),
                names.map { root.resolve("old/$it") },
                names.map { Finding(root.resolve("old/$it"), Problem.ProjectWithoutGit) } +
                    Finding(shop, Problem.IgnoredFiles(listOf("메모/", "data/", "docker-compose.dev.yml", "notes/"))) +
                    Finding(root.resolve("broken"), Problem.CheckFailed(FailureReason.GIT_FAILED, "cause of the failure")),
            ),
            noDocker,
        )
        for (window in listOf(40, 60, 88)) {
            val screen = CheckScreen(Korean, report, all = false, Charsets.UTF_8, window).render().replace(Regex("\u001b\\[[0-9;]*m"), "")
            screen.lines().forEach { assertTrue(cellWidth(it) <= window, "$window: $it") }
            (names + "docker-compose.dev.yml").forEach { assertContains(screen, it) }
        }
        val plain = CheckScreen(Korean, report, all = false, Charsets.UTF_8).render()
        assertEquals(1, plain.lines().count { "아직 조사하지 않는 것" in it && "bare 저장소" in it })
    }

    @Test
    fun `단어 사이에서만 나눈다`() {
        assertEquals(listOf("한글 ab", "cd"), foldWords("한글 ab cd", 8))
        assertEquals(listOf("a", "long-word", "b"), foldWords("a long-word b", 4))
        assertEquals(listOf("a  b"), foldWords("a  b", 10))
        assertEquals(listOf("a b"), foldWords("a b", null))
    }

    @Test
    fun `영어로 보여 준다`() {
        FakeRepository.create(root, "projects/study-board").commit("one")
        val docker = DockerCheckup(true, listOf(DockerFinding("shop-mysql", Problem.LocalDatabase("MySQL", true, listOf("shop-data")))))
        val screen = check(docker, English).stdout
        assertContains(screen, "What you would lose if you gave up this computer now\n\n  ● DANGER 1   ○ CAUTION 1   checked 1 repository\n")
        assertContains(screen, "study-board\n  ● No remote repository  1 commit\n")
        assertContains(screen, "Docker\n  ○ MySQL data            shop-mysql  running, Docker volume shop-data\n")
    }
}
