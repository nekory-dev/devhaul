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
import java.time.Duration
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
        assertContains(menu.text(), "> ● Play it safe     2 projects, 2.0 KB")
        assertContains(menu.text(), "  ○ blog      1.0 KB\n  ● practice  1.0 KB\n  ● shop      1.0 KB\n\n  Taking (2)   Leaving (1)")
        assertFalse("could be lost" in menu.text())
        menu.press("ArrowDown")
        assertEquals(paths("shop"), menu.picked)
        assertContains(menu.text(), "  ○ blog      1.0 KB\n  ○ practice  1.0 KB\n  ● shop      1.0 KB\n\n  Taking (1)   Leaving (2)\n  1 of the projects left behind could be lost")
        menu.press("ArrowDown")
        assertEquals(paths("blog", "practice", "shop"), menu.picked)
        assertContains(menu.text(), "  ● blog      1.0 KB\n  ● practice  1.0 KB")
        assertEquals(Screen.Next.DONE, menu.press("Enter"))
        assertEquals(Screen.Next.CANCEL, menu.press("Escape"))
    }

    @Test
    fun `두고 갈 것을 맨 위에 둔다`() {
        val menu = menu(listOf(status("a", Whereabouts.ONLY_HERE, now), status("b", Whereabouts.ONLY_HERE), status("c", Whereabouts.ONLY_HERE, now), status("d", Whereabouts.ON_REMOTE)))
        repeat(3) {
            assertEquals(listOf("d", "b", "a", "c"), Regex("(?m)^  [●○] (\\w) ").findAll(menu.text()).map { it.groupValues[1] }.toList())
            menu.press("ArrowDown")
        }
    }

    @Test
    fun `이유는 따로 열고 닫으면 고르던 자리로 돌아온다`() {
        val menu = menu()
        menu.press("ArrowDown")
        val before = menu.text()
        assertFalse("looks" in before.substringAfter("blog"))
        for (key in listOf("r", "ㄱ")) {
            menu.press(key)
            assertContains(menu.text(), "looks unneeded (2)\n  blog\n    on remote, committed 151 days ago, 40 lines, 1 day of work\n  practice\n")
            assertContains(menu.text(), "looks needed (1)\n  shop\n    no remote, edited today, 2,000 lines, 1 day of work")
            // 이유를 보는 동안의 Enter 나 Esc 는 닫기만 한다
            assertEquals(Screen.Next.CONTINUE, menu.press(if (key == "r") "Escape" else "Enter"))
            assertEquals(before, menu.text())
        }
        menu.press("r")
        assertEquals(Screen.Next.CANCEL, menu.press(KeyboardEvent("c", ctrl = true)))
    }

    @Test
    fun `필요 없어 보이는 것의 이유는 좁은 창에서도 한 줄이다`() {
        val status = ProjectStatus(root.resolve("study"), false, Whereabouts.ONLY_HERE, now.minus(Duration.ofDays(300)), Evidence(lines = 2627, days = 2))
        val screen = reasonsScreen(root, Advice(listOf(status), now), KoreanPack, Charsets.UTF_8)
        val lines = screen.lines(62, 24).map { it.replace(Regex("\u001B\\[[0-9;]*m"), "") }
        assertContains(lines, "    원격 없음, 300일 전 수정, 2,627줄, 2일 작업")
    }

    @Test
    fun `이유는 자르지 않고 끝까지 넘겨 볼 수 있다`() {
        val many = List(30) { status("group-with-a-long-name/project-with-a-long-name-$it", Whereabouts.ONLY_HERE) }
        for (width in listOf(30, 72)) for (height in listOf(8, 24)) {
            val menu = menu(many)
            menu.press("r")
            val seen = mutableListOf<String>()
            repeat(300) {
                val lines = menu.text(width, height).lines()
                assertTrue(lines.size < height && lines.all { cellWidth(it) <= width }, lines.joinToString("\n"))
                seen += lines
                menu.press("ArrowDown")
            }
            val all = seen.joinToString("") { it.trim() }
            assertTrue((0..29).all { "long-name-$it" in all }, "$width x $height")
            assertContains(all, "1 day of work")
        }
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
    fun `창을 넘치지 않고 다 못 보여 주면 두고 갈 것부터 보여 주고 나머지는 넘겨 본다`() {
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
        val first = menu.text(90, 24)
        assertTrue("○ project" in first && "recent" !in first, first)
        assertContains(first, "Leaving (40)")
        assertContains(first, "←→ scroll projects")
        // 끝까지 넘기면 모두 보이고, 크기는 잘리지 않는다
        val seen = mutableSetOf<String>()
        repeat(60) {
            seen += menu.text(40, 24).lines().filter { it.startsWith("  ●") || it.startsWith("  ○") }
            menu.press("ArrowRight")
        }
        assertTrue(seen.filter { "KB" !in it }.all { "Play" in it || "Travel" in it || "Take" in it }, seen.joinToString("\n"))
        assertContains(menu.text(90, 24), "/ 60")
        assertContains(menu.text(90, 24), "recent-19 ")
        repeat(60) { menu.press("ArrowLeft") }
        assertEquals(first, menu.text(90, 24))
    }

    @Test
    fun `기호를 못 쓰는 터미널에서도 고른 것을 알 수 있다`() {
        assertContains(menu(charset = Charsets.US_ASCII).text(), "> ! Play it safe")
        assertContains(menu(charset = Charsets.US_ASCII).text(), "Up/Down move")
    }
}
