package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import dev.devhaul.core.verify.Cause
import dev.devhaul.core.verify.CauseKind
import dev.devhaul.core.verify.Step
import dev.devhaul.core.verify.StepResult
import dev.devhaul.core.verify.StepState
import org.junit.jupiter.api.io.TempDir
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

    private val started = mutableListOf<Boolean>()

    private fun verify(input: UserInput, vararg args: String, result: StepResult = StepResult(Step.BUILD, StepState.PASSED)) =
        Verify(Korean, input, Charsets.UTF_8) { _, start, _ ->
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
    fun `아는 까닭이 없으면 도구가 남긴 말만 보여 준다`() {
        project()
        val failed = StepResult(Step.BUILD, StepState.FAILED, message = listOf("keys.properties \u001B[31m(No such file)"))
        val output = verify(Answers("y", "n"), result = failed).stdout
        assertContains(output, "Gradle 이 남긴 말:\n        keys.properties ")
        assertFalse("아는 원인을" in output)
        assertFalse("\u001B[31m(No" in output)
    }

    @Test
    fun `래퍼가 없으면 확인할 수 없다고 알린다`() {
        val result = verify(Answers("y"))
        assertEquals(1, result.statusCode)
        assertContains(result.output, "래퍼")
    }
}
