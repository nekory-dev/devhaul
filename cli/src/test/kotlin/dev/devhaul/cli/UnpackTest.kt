package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import dev.devhaul.core.git.FakeRepository
import dev.devhaul.core.pack.packBundle
import dev.devhaul.core.pack.planPack
import dev.devhaul.core.tools.InstalledTools
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 비밀번호 계산에 메모리를 많이 써서 하나씩 돌린다 */
@Execution(ExecutionMode.SAME_THREAD)
class UnpackTest {
    @TempDir
    lateinit var temp: Path

    private val password = "fake test password"
    private val target by lazy { temp.resolve("new") }

    private class Answers(password: String?, vararg lines: String, override val interactive: Boolean = true, then: String? = null) : UserInput {
        private val passwords = ArrayDeque(listOf(password, then))
        private val lines = ArrayDeque(lines.toList())
        override fun line(prompt: String) = lines.removeFirstOrNull()
        override fun password(prompt: String) = passwords.removeFirst()
    }

    private fun bundle(): Path {
        val root = temp.toRealPath()
        FakeRepository.create(root, "old/shop-api").commit("하나")
        root.resolve("old/shop-api/memo.txt").writeText("메모")
        root.resolve("old/shop-api/build.gradle").writeText("java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }")
        root.resolve("old/shop-api/.env").writeText("PASSWORD=fake-value")
        return packBundle(planPack(root.resolve("old")), emptySet(), root.resolve("a.haul"), password).bundle
    }

    private fun unpack(bundle: Path, vararg args: String, input: UserInput) = Unpack(Korean, input, ToolSystem({ InstalledTools(jdk = setOf(25), node = emptySet()) }, { null }, { error("설치하면 안 됨") }), Charsets.UTF_8).test(listOf(bundle.pathString) + args)

    @Test
    fun `내용을 보여 주고 확인받은 뒤에 복원한다`() {
        val bundle = bundle()
        val preview = unpack(bundle, "--preview", input = Answers(password))
        assertEquals(0, preview.statusCode, preview.output)
        assertContains(preview.stdout, "묶음에 이상이 없다: 프로젝트 1개")
        assertContains(preview.stdout, "묶음에 없는 것\n  ○ 비밀 파일 (1)\n      shop-api/.env")

        val refused = unpack(bundle, "--to", target.pathString, input = Answers(password, "n"))
        assertEquals(1, refused.statusCode)
        assertFalse(target.exists())

        val accepted = unpack(bundle, "--to", target.pathString, input = Answers(password, "y"))
        assertEquals(0, accepted.statusCode, accepted.output)
        assertEquals("메모", target.resolve("shop-api/memo.txt").readText())
        assertContains(accepted.stdout, "따로 가져오거나 새로 만들어야 하는 비밀 파일 (1)")

        assertContains(accepted.stdout, "× JDK 21  없음")

        // 다시 실행해도 이미 있는 프로젝트를 바꾸지 않는다
        target.resolve("shop-api/memo.txt").writeText("고침")
        val again = unpack(bundle, "--to", target.pathString, "--yes", input = Answers(password))
        assertEquals(1, again.statusCode)
        assertContains(again.output, "이미 있음")
        assertEquals("고침", target.resolve("shop-api/memo.txt").readText())
    }

    @Test
    fun `복원할 폴더를 묻고 확인받은 뒤에 쓴다`() {
        val bundle = bundle()
        assertEquals(1, unpack(bundle, input = Answers(password, target.pathString, "n")).statusCode)
        assertFalse(target.exists())
        val result = unpack(bundle, input = Answers(password, target.pathString, "y"))
        assertEquals(0, result.statusCode, result.output)
        assertEquals("메모", target.resolve("shop-api/memo.txt").readText())
    }

    @Test
    fun `적은 글을 폴더로 바꾼다`() {
        val home = Path.of(System.getProperty("user.home"))
        assertEquals(listOf(home, home.resolve("a"), temp, temp.resolve("b c")), listOf("~", "~/a", "", " \"b c\" ").map { typedFolder(it, temp) })
        assertEquals(null, typedFolder("a\u0000", temp))
        if (temp.fileSystem.separator == "\\") assertEquals(Path.of("E:\\"), typedFolder("E:", temp))
    }

    @Test
    fun `틀린 비밀번호와 손상된 묶음에서는 아무것도 쓰지 않는다`() {
        val bundle = bundle()
        val wrong = unpack(bundle, "--to", target.pathString, "--yes", input = Answers("wrong password"))
        assertEquals(1, wrong.statusCode)
        assertContains(wrong.output, "비밀번호가 틀렸거나")
        bundle.writeText("묶음이 아닌 파일")
        val damaged = unpack(bundle, "--to", target.pathString, "--yes", input = Answers(password))
        assertContains(damaged.output, "손상됐거나")
        assertFalse(target.exists())
    }

    @Test
    fun `비밀번호가 틀리면 다시 묻고 맞으면 이어서 복원한다`() {
        val bundle = bundle()
        val result = unpack(bundle, "--to", target.pathString, "--yes", input = Answers("wrong password", then = password))
        assertContains(result.output, "비밀번호가 틀렸거나")
        assertContains(result.output, "다시 입력한다")
        assertTrue(target.exists(), result.output)
        val unattended = unpack(bundle, input = Answers("wrong password", interactive = false, then = password))
        assertEquals(1, unattended.statusCode)
        assertFalse("다시 입력한다" in unattended.output)
    }

    @Test
    fun `터미널이 아니면 --yes 가 있어야 쓴다`() {
        val result = unpack(bundle(), "--to", target.pathString, input = Answers(password, interactive = false))
        assertEquals(1, result.statusCode)
        assertContains(result.output, "--yes")
        assertFalse(target.exists())
    }
}
