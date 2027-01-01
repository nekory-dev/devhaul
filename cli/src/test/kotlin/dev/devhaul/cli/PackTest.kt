package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.terminal.Terminal
import dev.devhaul.core.git.FakeRepository
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import kotlin.io.path.createDirectories
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 비밀번호 계산에 메모리를 많이 써서 하나씩 돌린다 */
@Execution(ExecutionMode.SAME_THREAD)
class PackTest {
    @TempDir
    lateinit var root: Path

    private val usb by lazy { root.resolve("usb").createDirectories() }
    private val good = "fake test password"

    private class Answers(vararg answers: String?, override val interactive: Boolean = true) : UserInput {
        private val left = ArrayDeque(answers.toList())
        override fun line(prompt: String) = left.removeFirst()
        override fun password(prompt: String) = left.removeFirstOrNull()
    }

    /** 목록에서 키를 차례로 누르는 사용자 */
    private class Keys(keys: List<String>, vararg answers: String) : UserInput {
        private val left = ArrayDeque(answers.toList())
        override val interactive = true
        override fun canPick(terminal: Terminal) = true
        private val pressed = ArrayDeque(keys)
        override fun <T> pick(screen: Screen<T>, terminal: Terminal): T? {
            while (true) when (screen.press(KeyboardEvent(pressed.removeFirst()))) {
                Screen.Next.CANCEL -> return null
                Screen.Next.DONE -> return screen.picked
                Screen.Next.CONTINUE -> {}
            }
        }
        override fun line(prompt: String) = left.removeFirst()
        override fun password(prompt: String) = left.removeFirst()
    }

    private fun project() {
        FakeRepository.create(root, "projects/shop-api").commit("하나")
        root.resolve("projects/shop-api/.env").writeText("PASSWORD=fake-value")
        root.resolve("projects/shop-api/release.jks").writeText("fake")
    }

    private fun pack(vararg args: String, input: UserInput = Answers(interactive = false), messages: Messages = Korean) =
        Pack(messages, input, Charsets.UTF_8).test(listOf(root.resolve("projects").createDirectories().pathString) + args)

    private fun bundles() = usb.listDirectoryEntries().map { it.name }

    @Test
    fun `저장 위치가 없으면 미리보기만 한다`() {
        project()
        val result = pack()
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "묶을 것: 프로젝트 1개")
        assertContains(result.stdout, "  ● 프로젝트 (1)\n      shop-api  ")
        assertContains(result.stdout, "묶지 않는 것\n  ○ 비밀 파일 (2)")
        assertContains(result.stdout, "아무것도 쓰지 않았다")
        assertFalse("fake-value" in result.output)
        // 물을 수 있어도 --preview 이면 묻지 않는다
        assertEquals(0, pack("--preview", "--to", usb.pathString, input = Answers()).statusCode)
        assertTrue(bundles().isEmpty())
    }

    @Test
    fun `저장할 폴더를 묻고 쓸 수 없으면 비밀번호를 받기 전에 다시 묻는다`() {
        project()
        val inside = root.resolve("projects/shop-api").pathString
        val result = pack(input = Answers(root.resolve("none").pathString, inside, "\"${usb.pathString}\"", good, good))
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "그런 폴더가 없다")
        assertContains(result.stdout, "shop-api")
        assertEquals(1, bundles().size)
        assertEquals(1, pack(input = Answers("")).statusCode)
        assertEquals(1, bundles().size)
    }

    @Test
    fun `다시 만들 수 있는 것은 이름마다 세고 Docker 는 묶지 않는다고 알린다`() {
        listOf("a", "b").forEach {
            root.resolve("projects/$it/node_modules").createDirectories()
            root.resolve("projects/$it/package.json").writeText("{}")
        }
        listOf("._a", "._b", "photo.jpg").forEach { root.resolve("projects/$it").writeText("") }
        val output = pack().stdout
        assertContains(output, "node_modules (2)")
        assertContains(output, "      photo.jpg\n      ._* (2)")
        assertContains(output, "Docker 의 DB")
    }

    @Test
    fun `비밀번호를 두 번 받아 묶는다`() {
        project()
        val result = pack("--to", usb.pathString, input = Answers(good, good))
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "묶고 확인했다")
        assertTrue(bundles().single().endsWith(".haul"))
        assertFalse(good in result.output)
    }

    @Test
    fun `비밀번호가 짧거나 다르거나 깨졌으면 쓰지 않는다`() {
        project()
        val answers = listOf(Answers("short"), Answers(good, "different password"), Answers("비밀번호\u0000비밀번호입니다"), Answers(null))
        answers.forEach { assertEquals(1, pack("--to", usb.pathString, input = it).statusCode) }
        assertTrue(bundles().isEmpty())
    }

    @Test
    fun `비밀번호가 틀리면 고른 것을 그대로 두고 다시 묻는다`() {
        project()
        val result = pack("--to", usb.pathString, input = Answers("short", good, "different password", good, good))
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "12자 이상이어야 한다")
        assertContains(result.stdout, "두 비밀번호가 다르다")
        assertEquals(1, bundles().size)
        // 사람이 답할 수 없으면 되풀이하지 않는다
        val unattended = pack("--to", usb.pathString, input = Answers("short", good, interactive = false))
        assertEquals(1, unattended.statusCode)
        assertContains(unattended.output, "아무것도 쓰지 않았다")
    }

    @Test
    fun `비밀 설정을 모두 묶을 때는 확인받고 키는 넣지 않는다`() {
        project()
        val refused = pack("--with-secrets", "--to", usb.pathString, input = Answers("n"))
        assertEquals(1, refused.statusCode)
        assertContains(refused.output, "취소했다")
        assertTrue(bundles().isEmpty())
        val unattended = pack("--with-secrets", "--to", usb.pathString, input = Answers(good, interactive = false))
        assertContains(unattended.output, "--yes")
        val accepted = pack("--with-secrets", "--to", usb.pathString, input = Answers("y", good, good))
        assertEquals(0, accepted.statusCode, accepted.output)
        assertContains(accepted.stdout, "● 비밀 파일 (1)")
        assertContains(accepted.stdout, "○ 비밀 파일 (1)")
    }

    @Test
    fun `비밀 파일을 파일이나 프로젝트로 고른다`() {
        project()
        val byProject = pack("--secret", "shop-api").stdout
        assertContains(byProject, "● 비밀 파일 (1)")
        val byFile = pack("--secret", "shop-api", "--secret", "shop-api/release.jks").stdout
        assertContains(byFile, "● 비밀 파일 (2)")
        val wrong = pack("--secret", "shop-api/none")
        assertEquals(1, wrong.statusCode)
        assertContains(wrong.output, "묶을 비밀 파일이 없는 위치")
    }

    @Test
    fun `목록에서 고른 프로젝트와 비밀 파일만 묶고 뺀 것을 알린다`() {
        project()
        root.resolve("projects/blog").createDirectories().resolve("package.json").writeText("{}")
        // blog 를 빼고 shop-api 의 .env 를 고른다
        val result = pack("--to", usb.pathString, input = Keys(listOf(" ", "ArrowDown", "ArrowDown", " ", "Enter"), "y", good, good))
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "묶을 것: 프로젝트 1개")
        assertContains(result.stdout, "● 두고 가는 프로젝트. 이 컴퓨터에만 있음 (1)\n      blog  2 B\n")
        assertContains(result.stdout, "● 비밀 파일 (1)")
        assertContains(result.stdout, "○ 비밀 파일 (1)")
        assertEquals(1, bundles().size)
    }

    @Test
    fun `프로젝트가 아닌 것도 목록에서 골라 묶고 복원한다`() {
        project()
        listOf("memo.md", "server.pem", "other.txt").forEach { root.resolve("projects/$it").writeText("fake") }
        // memo.md, other.txt, server.pem, shop-api 순서다
        val result = pack("--to", usb.pathString, input = Keys(listOf(" ", "ArrowDown", "ArrowDown", " ", "Enter"), good, good))
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "묶을 것: 프로젝트 1개")
        assertContains(result.stdout, "  ● 프로젝트가 아닌 것 (1)\n      memo.md  4 B\n  ● 비밀 파일 (1)\n      server.pem  4 B  (키)\n")
        assertContains(result.stdout, "  ○ 프로젝트에 들어 있지 않음 (1)\n      other.txt  4 B")
        val target = root.resolve("new")
        val restored = Unpack(Korean, Answers(good, "y"), charset = Charsets.UTF_8).test(listOf(usb.resolve(bundles().single()).pathString, "--to", target.pathString))
        assertEquals(0, restored.statusCode, restored.output)
        assertContains(restored.stdout, "  ● 프로젝트가 아닌 것 (2)\n      memo.md     4 B")
        assertContains(restored.stdout, "프로젝트 1개, 파일")
        assertEquals(listOf("memo.md", "server.pem", "shop-api"), target.listDirectoryEntries().map { it.name }.sorted())
    }

    private fun old(name: String) {
        val file = root.resolve("projects/$name").createDirectories().resolve("package.json")
        file.writeText("{}")
        file.setLastModifiedTime(FileTime.from(Instant.now() - Duration.ofDays(60)))
    }

    @Test
    fun `추천을 고르면 그대로 골라진 목록이 나오고 승인해야 묶는다`() {
        project()
        old("practice")
        val result = pack("--to", usb.pathString, input = Keys(listOf("ArrowDown", "Enter", "Enter"), "y", good, good))
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "묶을 것: 프로젝트 1개")
        assertContains(result.stdout, "이 컴퓨터에만 있음 (1)\n      practice  2 B\n")
        assertEquals(1, bundles().size)
    }

    @Test
    fun `잃는 것이 있으면 그냥 Enter 로는 승인되지 않고 목록으로 돌아간다`() {
        project()
        old("practice")
        // 가볍게를 고른 뒤 그냥 Enter 를 누르고, 목록에서 practice 를 다시 고른다
        val result = pack("--to", usb.pathString, input = Keys(listOf("ArrowDown", "Enter", "Enter", " ", "Enter"), "", good, good))
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "묶을 것: 프로젝트 2개")
        val cancelled = pack("--to", usb.pathString, input = Keys(listOf("ArrowDown", "Enter", "Enter", "Escape"), "n"))
        assertEquals(1, cancelled.statusCode)
        assertEquals(1, bundles().size)
    }

    @Test
    fun `목록에서 취소하면 아무것도 쓰지 않는다`() {
        project()
        val result = pack("--to", usb.pathString, input = Keys(listOf("Escape")))
        assertEquals(1, result.statusCode)
        assertContains(result.output, "취소했다")
        assertTrue(bundles().isEmpty())
    }

    @Test
    fun `--yes 를 붙이면 목록을 보여 주지 않는다`() {
        project()
        val result = pack("--yes", "--to", usb.pathString, input = Keys(listOf("Escape"), good, good))
        assertEquals(0, result.statusCode, result.output)
    }

    @Test
    fun `터미널이 아니면 비밀번호를 한 번만 읽는다`() {
        project()
        val result = pack("--to", usb.pathString, input = Answers(good, interactive = false), messages = English)
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "Packed and checked")
    }

    @Test
    fun `묶을 것이 없거나 읽지 못한 저장소가 있으면 1 로 끝낸다`() {
        assertEquals(1, pack().statusCode)
        project()
        root.resolve("projects/broken").createDirectories().resolve(".git").writeText("gitdir: 없는 폴더")
        val result = pack()
        assertEquals(1, result.statusCode)
        assertContains(result.stdout, "묶지 못하는 것\n  ● git 으로")
        // 못 묶는 저장소를 묶을 것으로 세지 않는다
        assertContains(result.stdout, "묶을 것: 프로젝트 1개")
    }

    @Test
    fun `이름과 크기를 만든다`() {
        val now = LocalDateTime.of(2026, 1, 2, 3, 4)
        val first = bundlePath(usb, now)
        assertEquals("devhaul-2026-01-02-0304.haul", first.name)
        first.writeText("")
        assertEquals("devhaul-2026-01-02-0304-2.haul", bundlePath(usb, now).name)
        assertEquals(listOf("5 B", "1.5 KB", "2.0 GB", "3.0 TB"), listOf(5, 1536, 2L shl 30, 3L shl 40).map { formatSize(it) })
    }
}
