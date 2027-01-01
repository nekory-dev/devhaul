package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.terminal.Terminal
import dev.devhaul.core.check.Checkup
import dev.devhaul.core.check.DockerCheckup
import dev.devhaul.core.check.DockerFinding
import dev.devhaul.core.check.FailureReason
import dev.devhaul.core.check.Finding
import dev.devhaul.core.check.Problem
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CheckBrowserTest {
    private val root = Path.of("projects").toAbsolutePath()
    private val shop = root.resolve("shop")
    private val blog = root.resolve("blog")
    private val docker = DockerCheckup(true, listOf(DockerFinding("shop-mysql", Problem.LocalDatabase("MySQL", true, listOf("shop-data")))))

    private fun report(findings: List<Finding>, docker: DockerCheckup = this.docker) =
        Report(root, Checkup(findings.map { it.path }.filter { it.parent == root }.distinct(), emptyList(), findings), docker)

    private val findings = listOf(
        Finding(blog, Problem.ProjectWithoutGit),
        Finding(shop, Problem.Stash(2)),
        Finding(shop, Problem.NoRemote(3)),
        Finding(shop.resolve(".env"), Problem.SecretSetting),
        Finding(root.resolve("broken"), Problem.CheckFailed(FailureReason.GIT_FAILED, "cause")),
    )

    private fun browser(findings: List<Finding> = this.findings) = CheckBrowser(English, report(findings), Charsets.UTF_8)
    private fun CheckBrowser.press(vararg keys: String) = keys.map { press(KeyboardEvent(it)) }.last()
    private fun CheckBrowser.text(width: Int = 90, height: Int = 30) = lines(width, height).joinToString("\n").replace(Regex("\u001B\\[[0-9;]*m"), "")

    @Test
    fun `심각한 정도를 오가면 그 목록만 보여 준다`() {
        val browser = browser()
        assertContains(browser.text(), "> ● Danger       2 projects\n  ○ Caution      1 project\n  ○ Docker       1\n  ○ Not checked  1\n")
        // 할 일이 있는 저장소가 Git 에 없기만 한 프로젝트보다 먼저다
        assertTrue(browser.text().indexOf("● shop") in 0 until browser.text().indexOf("● blog"), browser.text())
        assertFalse(".env" in browser.text())
        browser.press("ArrowDown")
        assertContains(browser.text(), "  ○ shop  ")
        assertFalse("blog" in browser.text())
        browser.press("ArrowDown")
        assertContains(browser.text(), "  ○ shop-mysql  MySQL data")
        browser.press("ArrowDown")
        assertContains(browser.text(), "  × broken  ")
        assertEquals(Screen.Next.DONE, browser.press("Enter"))
    }

    @Test
    fun `자세한 내용은 따로 열고 닫으면 돌아온다`() {
        val browser = browser()
        browser.press("ArrowDown")
        val before = browser.text()
        browser.press("r")
        assertContains(browser.text(), "Caution\n\nshop\n")
        assertContains(browser.text(), ".env")
        assertEquals(Screen.Next.CONTINUE, browser.press("Enter"))
        assertEquals(before, browser.text())
        browser.press("ArrowDown", "r")
        assertContains(browser.text(), "shop-mysql  running, Docker volume shop-data")
    }

    @Test
    fun `창을 넘치지 않고 끝까지 넘겨 보며 문제는 잘린 채로 적지 않는다`() {
        val many = List(40) { root.resolve("a-project-with-a-long-name-%02d".format(it)) }
        val browser = browser(many.flatMap { listOf(Finding(it, Problem.Stash(1)), Finding(it, Problem.NoRemote(1))) })
        val titles = listOf(Problem.Stash(1), Problem.NoRemote(1)).map(English::title)
        for (width in listOf(30, 50, 90)) for (height in listOf(8, 14, 30)) {
            val seen = mutableSetOf<String>()
            repeat(45) {
                val lines = browser.text(width, height).lines()
                assertTrue(lines.size < height && lines.all { cellWidth(it) <= width }, "$width x $height\n" + lines.joinToString("\n"))
                seen += lines.filter { it.startsWith("  ● a-") }
                browser.press("ArrowRight")
            }
            if (width == 90 && height == 30) assertEquals(40, seen.size)
            seen.forEach { line ->
                val note = line.substringAfter("  ● ").substringAfter("  ", "").trim()
                assertTrue(note.isEmpty() || titles.any { note.startsWith(it) } && (note.endsWith(" more") || titles.any { note.endsWith(it) }), line)
            }
            repeat(45) { browser.press("ArrowLeft") }
        }
    }

    @Test
    fun `휠은 목록만 넘기고 커서는 그대로 둔다`() {
        val browser = browser(List(40) { Finding(root.resolve("p%02d".format(it)), Problem.ProjectWithoutGit) })
        browser.text()
        browser.scroll(3)
        assertContains(browser.text(), "> ● Danger")
        assertTrue("p02" !in browser.text() && "p03" in browser.text(), browser.text())
        browser.scroll(-100)
        assertContains(browser.text(), "p00")
        browser.scroll(1000)
        assertContains(browser.text(), "p39")
        browser.press("r")
        browser.text()
        browser.scroll(3)
        assertContains(browser.text(), "  4-")
    }

    private class Viewer : UserInput {
        var opened = 0
        override val interactive = true
        override fun line(prompt: String) = null
        override fun password(prompt: String) = null
        override fun canPick(terminal: Terminal) = true
        override fun <T> pick(screen: Screen<T>, terminal: Terminal): T? {
            opened++
            return screen.picked
        }
    }

    @Test
    fun `터미널에서는 둘러본 뒤 요약만 남기고 옮길 결과는 글로 낸다`(@TempDir temp: Path) {
        temp.resolve("shop").createDirectories().resolve("package.json").writeText("{}")
        val viewer = Viewer()
        fun check(vararg args: String) = Check(English, Charsets.UTF_8, viewer) { docker }.test(listOf(temp.pathString) + args)
        val summary = check()
        assertEquals(0, summary.statusCode, summary.output)
        assertEquals(1, viewer.opened)
        assertContains(summary.stdout, "DANGER 1")
        assertContains(summary.stdout, "devhaul check --all")
        assertFalse("shop-mysql" in summary.stdout)
        for (option in listOf("--all", "--json", "--redact")) check(option)
        assertEquals(1, viewer.opened)
        assertContains(check("--all").stdout, "shop-mysql")
    }
}
