package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import java.io.IOException
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class UpdateTest {
    private class Answer(private val answer: String?, override val interactive: Boolean = true) : UserInput {
        override fun line(prompt: String) = answer
        override fun password(prompt: String): String? = null
    }

    private class FakeInstallation(
        private val latest: () -> String?,
        private val folder: Path? = Path.of("installed"),
        private val exitCode: Int? = 0,
    ) : Installation() {
        var installs = 0
        override val version = "0.1.1"
        override fun folder() = folder
        override fun latest() = latest.invoke()
        override fun install(folder: Path, text: UpdateMessages, unattended: Boolean): Int? {
            installs++
            return exitCode
        }
    }

    private fun run(installation: Installation, vararg options: String, input: UserInput = Answer("y")) =
        Update(Korean, input, installation).test(options.toList())

    @Test
    fun `최신이면 아무것도 하지 않는다`() {
        val installation = FakeInstallation({ "0.1.1" })
        val result = run(installation)
        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "최신 버전이다")
        assertEquals(0, installation.installs)
    }

    @Test
    fun `버전과 바뀐 점을 보여 주고 동의하면 업데이트한다`() {
        val installation = FakeInstallation({ "0.2.0" })
        val result = run(installation)
        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "releases/tag/v0.2.0")
        assertEquals(1, installation.installs)
    }

    @Test
    fun `동의하지 않거나 물을 수 없으면 바꾸지 않는다`() {
        val installation = FakeInstallation({ "0.2.0" })
        assertContains(run(installation, input = Answer("")).stdout, "아무것도 바꾸지 않았다")
        assertEquals(0, run(installation, input = Answer(null)).statusCode)
        assertEquals(1, run(installation, input = Answer("y", interactive = false)).statusCode)
        assertEquals(0, installation.installs)
        assertEquals(0, run(installation, "--yes", input = Answer(null, interactive = false)).statusCode)
        assertEquals(1, installation.installs)
    }

    @Test
    fun `직접 압축을 푼 것은 바꾸지 않고 주소를 알린다`() {
        val installation = FakeInstallation({ "0.2.0" }, folder = null)
        val result = run(installation, "--yes")
        assertEquals(1, result.statusCode)
        assertContains(result.stderr, "releases/latest")
        assertEquals(0, installation.installs)
    }

    @Test
    fun `실패하면 이유를 알리고 1 로 끝낸다`() {
        assertContains(run(FakeInstallation({ throw IOException("no route") })).stderr, "no route")
        assertContains(run(FakeInstallation({ null })).stderr, "이 컴퓨터용 파일이 없다")
        assertEquals(1, run(FakeInstallation({ "0.2.0" }, exitCode = 7)).statusCode)
        assertContains(run(FakeInstallation({ "0.2.0" }, exitCode = null)).stdout, "새 창에서")
    }

    @Test
    fun `설치 스크립트가 프로그램에 들어 있다`() {
        listOf("/install.ps1", "/install.sh").forEach { assertNotNull(Update::class.java.getResource(it), it) }
    }

    @Test
    fun `새 창의 스크립트에서 따옴표가 문장을 끝내지 않는다`() {
        val text = object : UpdateMessages by EnglishUpdate {
            override val closing = "it's done"
        }
        assertContains(windowScript(text, unattended = true), "'it''s done'")
    }
}
