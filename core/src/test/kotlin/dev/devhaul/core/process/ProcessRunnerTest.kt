package dev.devhaul.core.process

import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.TimeoutException
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ProcessRunnerTest {
    @TempDir
    lateinit var root: Path

    private val java = Path.of(System.getProperty("java.home"), "bin", "java").pathString

    @Test
    fun `없는 프로그램은 IOException 으로 알린다`() {
        assertFailsWith<IOException> { runProcess(listOf("devhaul-no-such-program")) }
    }

    @Test
    fun `끝나지 않는 프로그램을 종료시킨다`() {
        val source = root.resolve("Sleep.java")
        source.writeText("class Sleep { public static void main(String[] a) throws Exception { Thread.sleep(60_000); } }")
        assertFailsWith<TimeoutException> { runProcess(listOf(java, source.pathString), Duration.ofSeconds(1)) }
    }

    @Test
    fun `읽던 출력이 종료하면서 닫혀도 시간 초과로 알린다`() {
        // 닫히는 순간에 따라 결과가 달라질 수 있어 여러 번 확인한다
        val source = root.resolve("Print.java")
        source.writeText("class Print { public static void main(String[] a) { while (true) System.out.println(\"x\"); } }")
        repeat(10) {
            assertFailsWith<TimeoutException> { runProcess(listOf(java, source.pathString), Duration.ofMillis(700)) }
        }
    }

    @Test
    fun `제한 시간 안에 끝나면 결과를 돌려준다`() {
        assertEquals(0, runProcess(listOf("git", "--version"), Duration.ofSeconds(30)).exitCode)
    }
}
