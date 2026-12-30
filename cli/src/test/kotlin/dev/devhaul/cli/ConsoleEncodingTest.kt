package dev.devhaul.cli

import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// PowerShell 은 느린 CI 컴퓨터에서 켜는 데만 1분 가까이 걸릴 때가 있어 한꺼번에 띄우지 않는다
@Execution(ExecutionMode.SAME_THREAD)
class ConsoleEncodingTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `코드 페이지 번호에 맞는 인코딩을 고른다`() {
        assertEquals(Charsets.UTF_8, charsetOf(65001))
        assertEquals(charset("MS949"), charsetOf(949))
        assertEquals(charset("windows-31j"), charsetOf(932))
        assertEquals(charset("windows-1252"), charsetOf(1252))
        assertEquals(charset("IBM437"), charsetOf(437))
        assertNull(charsetOf(1))
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    fun `PowerShell 이 UTF-8 이어도 넘겨받은 한글이 깨지지 않는다`() = assertReadable(65001)

    @Test
    @EnabledOnOs(OS.WINDOWS)
    fun `PowerShell 이 MS949 여도 넘겨받은 한글이 깨지지 않는다`() = assertReadable(949)

    /** [1] 실제 PowerShell 에서 결과를 변수로 넘겨받아 파일에 적게 하고 확인 */
    private fun assertReadable(codePage: Int) {
        val result = temp.resolve("result.txt")
        val script = "[Console]::OutputEncoding = [Text.Encoding]::GetEncoding($codePage); " +
            "\$lines = & \$env:TEST_JAVA --enable-native-access=ALL-UNNAMED dev.devhaul.cli.MainKt --help; " +
            "[IO.File]::WriteAllText(\$env:TEST_RESULT, (\$lines -join ' '))"
        val process = ProcessBuilder("powershell", "-NoProfile", "-Command", script)
            .redirectErrorStream(true)
            .redirectOutput(temp.resolve("log.txt").toFile())
            .apply {
                environment()["TEST_JAVA"] = Path.of(System.getProperty("java.home"), "bin", "java.exe").toString()
                environment()["TEST_RESULT"] = result.toString()
                environment()["CLASSPATH"] = System.getProperty("java.class.path")
                environment()["DEVHAUL_LANG"] = "ko"
            }
            .start()
        assertTrue(process.waitFor(180, TimeUnit.SECONDS), "PowerShell 이 끝나지 않음")
        assertContains(result.readText(), "개발 환경을 다른 컴퓨터로")
    }
}
