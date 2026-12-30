package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.context
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.core.terminal
import com.github.ajalt.clikt.testing.test
import com.github.ajalt.mordant.terminal.Terminal
import com.github.ajalt.mordant.terminal.TerminalRecorder
import dev.devhaul.core.git.FakeRepository
import dev.devhaul.core.tools.InstalledTools
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import java.net.InetAddress
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** 비밀번호 계산에 메모리를 많이 써서 하나씩 돌린다 */
@Execution(ExecutionMode.SAME_THREAD)
class TransferTest {
    @TempDir
    lateinit var temp: Path

    private val target by lazy { temp.resolve("new") }

    private class Answers(vararg answers: String?, override val interactive: Boolean = true) : UserInput {
        private val left = ArrayDeque(answers.toList())
        override fun line(prompt: String) = left.removeFirst()
        override fun password(prompt: String) = left.removeFirst()
    }

    /** 다른 스레드에서 실행하는 send */
    private inner class Sending(idle: Duration = Duration.ofMinutes(5)) {
        private val screen = TerminalRecorder()
        private val command: CliktCommand = Send(Korean, Answers(), idle, InetAddress.getLoopbackAddress()) { listOf("127.0.0.1", "10.0.0.9") }.context { terminal = Terminal(terminalInterface = screen) }
        val exitCode: CompletableFuture<Int> = CompletableFuture.supplyAsync {
            try {
                command.parse(listOf(temp.resolve("old").pathString))
                0
            } catch (e: CliktError) {
                e.statusCode
            }
        }
        val output get() = screen.output()
        val address: String by lazy { find("devhaul receive (\\S+)") }
        val code: String by lazy { find("(\\w+(?:-\\w+){5})") }

        private fun find(pattern: String): String {
            repeat(600) {
                Regex(pattern).find(output)?.let { return it.groupValues[1] }
                Thread.sleep(50)
            }
            error("보낼 준비가 되지 않음: $output")
        }
    }

    private fun project() {
        val root = temp.toRealPath()
        FakeRepository.create(root, "old/shop-api").commit("하나")
        root.resolve("old/shop-api/memo.txt").writeText("메모")
        root.resolve("old/shop-api/.env").writeText("PASSWORD=fake-value")
    }

    private fun receive(address: String, vararg args: String, input: UserInput) =
        Receive(Korean, input, ToolSystem({ InstalledTools(jdk = setOf(25), node = emptySet()) }, { null }, { error("설치하면 안 됨") })).test(listOf(address) + args)

    @Test
    fun `코드로 받아 복원하면 보낸 쪽도 끝난다`() {
        project()
        val sending = Sending()
        // 취소하면 보낸 쪽은 계속 기다린다. 단어를 잘못 적거나 다른 코드를 넣으면 다시 묻는다
        val other = List(6) { "ability" }.joinToString(" ")
        val cancelled = receive(sending.address, input = Answers("wrongg", sending.code.replace('-', ' '), target.pathString, "n"))
        assertEquals(1, cancelled.statusCode, cancelled.output)
        assertContains(cancelled.output, "코드에 쓰지 않는 단어가 있다. 다시 확인한다: wrongg")
        assertFalse(target.exists())
        assertFalse(sending.exitCode.isDone)

        val received = receive(sending.address, input = Answers(other, sending.code, target.pathString, "y"))
        assertEquals(0, received.statusCode, received.output)
        assertContains(received.output, "코드가 맞지 않는다")
        assertEquals("메모", target.resolve("shop-api/memo.txt").readText())
        assertContains(received.output, "따로 가져오거나 새로 만들어야 하는 비밀 파일 (1)")

        assertEquals(0, sending.exitCode.get(20, TimeUnit.SECONDS), sending.output)
        assertContains(sending.output, "새 컴퓨터가 복원을 마쳤다")
        assertContains(sending.output, "다른 주소로 해 본다: 10.0.0.9")
        assertFalse("fake-value" in sending.output + received.output)
    }

    @Test
    fun `터미널이 아니면 옵션과 표준 입력으로 받는다`() {
        project()
        val sending = Sending()
        val without = receive(sending.address, input = Answers(sending.code, interactive = false))
        assertContains(without.output, "--to <폴더> 와 --yes")
        val wrong = receive(sending.address, "--to", target.pathString, "--yes", input = Answers("ability", interactive = false))
        assertEquals(1, wrong.statusCode)
        assertFalse(target.exists())
        val received = receive(sending.address, "--to", target.pathString, "--yes", input = Answers(sending.code, interactive = false))
        assertEquals(0, received.statusCode, received.output)
        assertEquals(0, sending.exitCode.get(20, TimeUnit.SECONDS))
    }

    @Test
    fun `아무도 접속하지 않으면 끝내고 접속할 수 없으면 까닭을 알린다`() {
        project()
        val sending = Sending(Duration.ZERO)
        assertEquals(1, sending.exitCode.get(60, TimeUnit.SECONDS))
        assertContains(sending.output, "접속한 컴퓨터가 없어 끝냈다")
        val code = List(6) { "ability" }.joinToString(" ")
        val refused = receive("127.0.0.1:1", input = Answers(code))
        assertEquals(1, refused.statusCode)
        assertContains(refused.output, "켜져 있는 devhaul send 가 없다")
        assertContains(receive("http://a", input = Answers()).output, "주소를 읽을 수 없다")
        val offline = Send(Korean, Answers()) { emptyList() }.test(listOf(temp.resolve("old").pathString))
        assertContains(offline.output, "네트워크에 연결되어 있지 않다")
    }
}
