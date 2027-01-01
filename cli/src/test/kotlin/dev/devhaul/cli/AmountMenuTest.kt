package dev.devhaul.cli

import com.github.ajalt.mordant.input.KeyboardEvent
import dev.devhaul.core.pack.Advice
import dev.devhaul.core.pack.Evidence
import dev.devhaul.core.pack.PackFile
import dev.devhaul.core.pack.PackPlan
import dev.devhaul.core.pack.ProjectStatus
import dev.devhaul.core.pack.SecretFile
import dev.devhaul.core.pack.Whereabouts
import java.nio.charset.Charset
import java.nio.file.Path
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AmountMenuTest {
    private val root = Path.of("projects").toAbsolutePath()
    private val now = Instant.parse("2026-06-15T12:00:00Z")
    private val old = Instant.parse("2026-01-15T12:00:00Z")

    private fun status(name: String, place: Whereabouts, worked: Instant = old) =
        ProjectStatus(root.resolve(name), place == Whereabouts.ON_REMOTE, place, worked, Evidence(lines = if (worked == old) 40 else 2000, days = 1))

    private val statuses = listOf(
        status("blog", Whereabouts.ON_REMOTE),
        status("practice", Whereabouts.ONLY_HERE),
        status("shop", Whereabouts.ONLY_HERE, now),
    )

    private fun menu(statuses: List<ProjectStatus> = this.statuses, named: Set<Path> = emptySet(), charset: Charset = Charsets.UTF_8, secrets: List<SecretFile> = emptyList()): AmountMenu {
        val paths = statuses.map { it.path }
        val plan = PackPlan(root, paths, paths.map { PackFile(it.resolve("a"), 1024) }, emptyList(), emptyList(), secrets, emptyList(), emptyList())
        return AmountMenu(root, plan, Advice(statuses, now), named, EnglishPack, charset)
    }

    private fun AmountMenu.press(key: String) = press(KeyboardEvent(key))
    private fun AmountMenu.text(width: Int = 90, height: Int = 30) = lines(width, height).joinToString("\n").replace(Regex("\u001B\\[[0-9;]*m"), "")
    private fun paths(vararg names: String) = names.map(root::resolve).toSet()

    @Test
    fun `안전한 것에서 시작하고 커서를 옮기면 자리는 그대로이고 기호만 바뀐다`() {
        val menu = menu()
        assertEquals(paths("practice", "shop"), menu.picked)
        assertContains(menu.text(130), "> ● Play it safe     2 projects, 2.0 KB")
        assertContains(menu.text(130), "  ○ blog      1.0 KB  on the remote  looks unneeded  last commit 2026-01-15, 40 lines of code")
        assertContains(menu.text(130), "  ● practice  1.0 KB  looks unneeded")
        assertContains(menu.text(130), "  ● shop      1.0 KB  looks needed    last changed 2026-06-15, 2,000 lines of code, worked on 1 day\n\n  Taking (2)   Leaving (1)")
        menu.press("ArrowDown")
        assertEquals(paths("shop"), menu.picked)
        assertContains(menu.text(130), "  ○ practice  1.0 KB  only on this computer  looks unneeded")
        menu.press("ArrowDown")
        assertEquals(paths("blog", "practice", "shop"), menu.picked)
        assertContains(menu.text(130), "  ● practice  1.0 KB  looks unneeded")
        assertEquals(Screen.Next.DONE, menu.press("Enter"))
        assertEquals(Screen.Next.CANCEL, menu.press("Escape"))
    }

    @Test
    fun `비밀 파일을 묶으라고 한 프로젝트는 두고 가라고 하지 않는다`() {
        assertTrue(menu(named = paths("blog")).picked.containsAll(paths("blog")))
    }

    @Test
    fun `비밀 파일은 다음 화면에서 고른다고 알린다`() {
        val menu = menu(secrets = listOf("blog", "practice", "shop").map { SecretFile(root.resolve("$it/.env"), 1, 0, bulk = true) })
        assertContains(menu.text(), "You choose 2 secret files on the next screen")
        assertFalse("secret" in menu().text())
    }

    @Test
    fun `두고 갈 것이 없으면 물을 것이 없다`() {
        assertTrue(menu(listOf(status("shop", Whereabouts.ONLY_HERE, now))).trivial)
        assertFalse(menu().trivial)
    }

    @Test
    fun `창을 넘치지 않고 다 못 보여 주면 바뀌는 것부터 보여 주고 개수를 알린다`() {
        val many = List(20) { status("recent-$it", Whereabouts.ONLY_HERE, now) } + List(40) { status("project-with-a-long-name-$it", if (it % 2 == 0) Whereabouts.ON_REMOTE else Whereabouts.ONLY_HERE) }
        val menu = menu(many)
        repeat(3) {
            for (width in listOf(30, 60, 90)) for (height in listOf(8, 14, 24, 60)) {
                val lines = menu.text(width, height).lines()
                assertTrue(lines.size < height, "$width x $height: ${lines.size}줄")
                assertTrue(lines.all { cellWidth(it) <= width }, lines.joinToString("\n"))
            }
            menu.press("ArrowDown")
        }
        menu.press("ArrowDown")
        val shown = menu.text(90, 24)
        val rows = shown.lines().count { "○ project" in it }
        assertTrue(rows > 0 && "recent" !in shown, shown)
        assertContains(shown, "Leaving (40)")
        assertContains(shown, "and ${60 - rows} more")
    }

    @Test
    fun `기호를 못 쓰는 터미널에서도 고른 것을 알 수 있다`() {
        assertContains(menu(charset = Charsets.US_ASCII).text(), "> ! Play it safe")
        assertContains(menu(charset = Charsets.US_ASCII).text(), "Up/Down move")
    }
}
