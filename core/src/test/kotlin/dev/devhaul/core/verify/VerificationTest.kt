package dev.devhaul.core.verify

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Duration
import java.time.Instant
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import javax.tools.ToolProvider
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.outputStream
import kotlin.io.path.pathString
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VerificationTest {
    @TempDir
    lateinit var root: Path

    /** 실제 Gradle 대신 인자를 적어 두고 정해진 코드로 끝나는 래퍼 */
    private fun project(name: String, assemble: Int = 0, test: Int = 0, output: String = "ok"): VerifyTarget {
        val folder = root.resolve(name).createDirectories()
        folder.resolve("out.txt").writeText(output)
        folder.resolve("gradlew").writeText(
            "cd \"$(dirname \"$0\")\"\ncat out.txt\necho \"$*\" >> ran.txt\ncase \"$*\" in *assemble*) exit $assemble;; *) exit $test;; esac\n",
        )
        folder.resolve("gradlew.bat").writeText(
            "@echo off\r\ncd /d \"%~dp0\"\r\ntype out.txt\r\necho %*>> ran.txt\r\necho %* | findstr assemble >nul && exit /b $assemble\r\nexit /b $test\r\n",
        )
        return findTargets(folder).single()
    }

    private fun app(target: VerifyTarget, code: String) {
        val source = root.resolve("src/${target.folder.fileName}/App.java").createParentDirectories()
        source.writeText("public class App { public static void main(String[] a) throws Exception { $code } }")
        check(ToolProvider.getSystemJavaCompiler().run(null, null, null, source.pathString) == 0)
        val manifest = Manifest("Manifest-Version: 1.0\nMain-Class: App\nStart-Class: App\nBuild-Jdk-Spec: ${Runtime.version().feature()}\n".byteInputStream())
        JarOutputStream(target.folder.resolve("build/libs/app.jar").createParentDirectories().outputStream(), manifest).use {
            it.putNextEntry(JarEntry("App.class"))
            it.write(source.resolveSibling("App.class").readBytes())
        }
    }

    private fun states(results: List<StepResult>) = results.map { it.step to it.state }

    @Test
    fun `켜진 앱을 알아보고 끈다`() {
        val target = project("shop api")
        app(
            target,
            """java.nio.file.Files.writeString(java.nio.file.Path.of("pid.txt"), ProcessHandle.current().pid() + " " + String.join(" ", a));
            System.out.println("Started App in 1.2 seconds (process running for 2)"); Thread.sleep(600_000);""",
        )
        assertEquals(listOf(Step.BUILD, Step.TEST, Step.START).map { it to StepState.PASSED }, states(verify(target, start = true)))
        val (pid, port) = target.folder.resolve("pid.txt").readText().split(" ")
        assertEquals("--server.port=0", port)
        assertFalse(ProcessHandle.of(pid.toLong()).map { it.isAlive }.orElse(false))
    }

    @Test
    fun `허락하지 않으면 앱을 켜지 않는다`() {
        val target = project("shop")
        app(target, """java.nio.file.Files.writeString(java.nio.file.Path.of("pid.txt"), "x");""")
        assertEquals(listOf(Step.BUILD, Step.TEST), verify(target, start = false).map { it.step })
        assertFalse(target.folder.resolve("pid.txt").exists())
    }

    @Test
    fun `앱이 실패하거나 준비되지 않으면 성공이라고 하지 않는다`() {
        val failing = project("failing")
        app(failing, """System.out.println("Could not resolve placeholder 'JWT_SECRET' in value"); System.exit(1);""")
        val failed = verify(failing, start = true).last()
        assertEquals(StepState.FAILED, failed.state)
        assertEquals(listOf(Cause(CauseKind.SETTING, listOf("JWT_SECRET"))), failed.causes)

        val silent = project("silent")
        app(silent, "Thread.sleep(600_000);")
        assertEquals(StepState.TIMED_OUT, verify(silent, start = true, startTimeout = Duration.ofSeconds(2)).last().state)
    }

    @Test
    fun `빌드가 실패하면 멈추고 까닭을 알린다`() {
        val target = project("old", assemble = 1, output = "Could not resolve all dependencies. Cannot find a Java installation on your machine matching: {languageVersion=21}")
        target.folder.resolve(".env.example").writeText("A=")
        val results = verify(target, start = true)
        assertEquals(listOf(Step.BUILD to StepState.FAILED, Step.TEST to StepState.SKIPPED, Step.START to StepState.SKIPPED), states(results))
        assertEquals(listOf(CauseKind.JDK, CauseKind.ENV_FILE), results.first().causes.map { it.kind })
        assertEquals(1, target.folder.resolve("ran.txt").readText().trim().lines().size)
    }

    @Test
    fun `시험이 실패한 까닭을 결과 파일에서 찾는다`() {
        val target = project("db", test = 1)
        val report = target.folder.resolve("build/test-results/test/T.xml").createParentDirectories()
        report.writeText("<failure>Communications link failure</failure>")
        // 컴퓨터가 바빠 늦게 시작해도 이번 결과로 보이게 한다
        report.setLastModifiedTime(FileTime.from(Instant.now() + Duration.ofMinutes(5)))
        val results = verify(target, start = false)
        assertEquals(StepState.FAILED, results.last().state)
        assertEquals(listOf(Cause(CauseKind.DATABASE)), results.last().causes)
    }

    @Test
    fun `래퍼가 있는 바깥 폴더만 고른다`() {
        project("mono/backend")
        project("mono/backend/sample")
        assertEquals(listOf(root.resolve("mono/backend")), findTargets(root.resolve("mono")).map { it.folder })
        assertTrue(findTargets(root.resolve("mono/backend/none").createDirectories()).isEmpty())
    }

    @Test
    fun `컴파일되지 않는 파일과 줄을 알아낸다`() {
        val output = """
            w: file:///C:/work/shop/src/main/kotlin/Old.kt:1:1 deprecated
            e: file:///C:/work/shop/src/main/kotlin/Book.kt:34:5 Syntax error: secret-in-code
            e: file:///C:/work/shop/src/main/kotlin/Book.kt:34:6 Syntax error
            C:\\work\\shop\\src\\A.java:12: error: ';' expected
            /work/shop/src/B.java:3: 경고: [removal]
        """.trimIndent()
        assertEquals(listOf(Cause(CauseKind.COMPILE, listOf("Book.kt:34", "A.java:12"))), findCauses(output))
        assertEquals(listOf(Cause(CauseKind.COMPILE, listOf("C.java:7"))), findCauses("[ERROR] /work/shop/src/C.java:[7,20] cannot find symbol"))
        assertEquals(emptyList(), findCauses("Started at Main.java:10\n[ERROR] Failed to execute goal"))
    }
}
