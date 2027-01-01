package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import dev.devhaul.core.ai.FailureReader
import dev.devhaul.core.ai.ReaderState
import dev.devhaul.core.verify.Cause
import dev.devhaul.core.verify.CauseKind
import dev.devhaul.core.verify.Step
import dev.devhaul.core.verify.StepResult
import dev.devhaul.core.verify.StepState
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VerifyTest {
    @TempDir
    lateinit var root: Path

    private class Answers(vararg answers: String, override val interactive: Boolean = true) : UserInput {
        private val left = ArrayDeque(answers.toList())
        override fun line(prompt: String) = left.removeFirstOrNull()
        override fun password(prompt: String) = null
    }

    /** 정해 둔 답을 하는 가짜 AI. 답이 없으면 실패한다 */
    private class Reader(private val state: ReaderState, private val answer: String? = null) : FailureReader {
        override fun state() = state
        override fun explain(message: List<String>, language: String) = answer ?: throw IOException("fake")
    }

    private val started = mutableListOf<Boolean>()

    private fun verify(input: UserInput, vararg args: String, result: StepResult = StepResult(Step.BUILD, StepState.PASSED), reader: FailureReader = Reader(ReaderState.ABSENT)) =
        Verify(Korean, input, Charsets.UTF_8, reader) { _, start, _ ->
            started += start
            listOf(result)
        }.test(listOf(root.pathString) + args)

    private fun project() = listOf("build.gradle", "gradlew", "gradlew.bat").forEach { root.resolve("shop/$it").createParentDirectories().writeText("") }

    @Test
    fun `빌드와 앱 기동을 따로 허락받는다`() {
        project()
        assertContains(verify(Answers("n")).output, "아무것도 실행하지 않았다")
        assertContains(verify(Answers(interactive = false)).output, "--yes")
        assertTrue(started.isEmpty())

        assertEquals(0, verify(Answers("y", "n")).statusCode)
        assertEquals(0, verify(Answers("y", "y")).statusCode)
        // --yes 는 앱을 켜는 것까지 허락하지 않는다
        verify(Answers(interactive = false), "--yes")
        verify(Answers(interactive = false), "--yes", "--start")
        assertEquals(listOf(false, true, false, true), started)
    }

    @Test
    fun `실패하면 까닭과 직접 해 볼 명령을 보여 주고 1 로 끝낸다`() {
        project()
        val command = listOf(root.toRealPath().resolve("shop/gradlew.bat").pathString, "assemble")
        val result = verify(Answers("y", "n"), result = StepResult(Step.BUILD, StepState.FAILED, command, listOf(Cause(CauseKind.DATABASE))))
        assertEquals(1, result.statusCode)
        assertContains(result.stdout, "× 빌드  실패")
        assertContains(result.stdout, "DB 를 쓰지 못했다")
        assertContains(result.stdout, "gradlew.bat assemble")
        assertTrue(root.pathString !in result.stdout)
    }

    @Test
    fun `남긴 말을 보여 주고 AI 의 설명은 허락했을 때만 그 아래에 붙인다`() {
        project()
        val failed = StepResult(Step.BUILD, StepState.FAILED, message = listOf("keys.properties (No such file)"))
        fun run(reader: Reader, vararg answers: String) = verify(Answers(*answers), result = failed, reader = reader).stdout
        val ready = Reader(ReaderState.READY, "keys.properties 가 \u001B[31m없다")

        val explained = run(ready, "y", "n", "y")
        val parts = listOf("Gradle 이 남긴 말:", "keys.properties (No such file)", "틀릴 수 있음", "keys.properties 가 ").map(explained::indexOf)
        assertEquals(parts.filter { it >= 0 }.sorted(), parts)
        assertFalse("아는 원인을" in explained)
        assertFalse("\u001B[31m없다" in explained)

        for (output in listOf(run(ready, "y", "n", "n"), run(Reader(ReaderState.ABSENT), "y", "n"))) {
            assertContains(output, "keys.properties (No such file)")
            assertFalse("AI" in output)
        }
        assertContains(run(Reader(ReaderState.READY), "y", "n", "y"), "답하지 않았다")
        assertContains(run(Reader(ReaderState.NO_MODEL), "y", "n"), "ollama pull")
        // 규칙이 까닭을 알면 AI 에게 묻지 않는다
        val known = failed.copy(causes = listOf(Cause(CauseKind.PROGRAM, listOf("npm"))))
        assertFalse("AI" in verify(Answers("y", "n", "y"), result = known, reader = ready).stdout)
        // --yes 는 AI 를 쓰는 것까지 허락하지 않는다
        assertFalse("AI" in verify(Answers("y"), "--yes", result = failed, reader = ready).stdout)
    }

    @Test
    fun `래퍼가 없으면 확인할 수 없다고 알린다`() {
        val result = verify(Answers("y"))
        assertEquals(1, result.statusCode)
        assertContains(result.output, "래퍼")
    }
}
