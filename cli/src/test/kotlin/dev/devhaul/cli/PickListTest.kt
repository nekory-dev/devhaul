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

class PickListTest {
    private val root = Path.of("projects").toAbsolutePath()
    private val blog = root.resolve("blog")
    private val shop = root.resolve("shop")
    private val env = shop.resolve(".env")
    private val key = shop.resolve("release.jks")

    private fun plan(projects: List<Path> = listOf(blog, shop)) = PackPlan(
        base = root,
        projects = projects,
        files = projects.map { PackFile(it.resolve("a.txt"), 1024) },
        emptyFolders = emptyList(),
        links = emptyList(),
        secrets = listOf(SecretFile(env, 7, 0, bulk = true), SecretFile(key, 9, 0, bulk = false)),
        notes = emptyList(),
        outside = emptyList(),
    )

    private fun list(plan: PackPlan = plan(), chosen: Set<Path> = emptySet(), charset: Charset = Charsets.UTF_8) = PickList(root, plan, chosen, EnglishPack, charset)
    private fun PickList.press(vararg keys: String) = keys.map { press(KeyboardEvent(it)) }.last()

    @Test
    fun `프로젝트는 모두 고르고 비밀 파일은 빼고 시작한다`() {
        assertEquals(Picked(setOf(blog, shop), emptySet()), list().picked)
        assertEquals(setOf(env), list(chosen = setOf(env)).picked.secrets)
    }

    @Test
    fun `프로젝트를 빼면 비밀 파일도 빠지고 비밀 파일을 고르면 프로젝트도 들어간다`() {
        val list = list(chosen = setOf(env))
        list.press("ArrowDown", " ")
        assertEquals(Picked(setOf(blog), emptySet()), list.picked)
        list.press("End", " ")
        assertEquals(Picked(setOf(blog, shop), setOf(key)), list.picked)
    }

    @Test
    fun `휠은 목록을 넘기고 커서는 보이는 곳 안에 있으며 고른 것은 바뀌지 않는다`() {
        val projects = List(40) { root.resolve("p%02d".format(it)) }
        val list = list(plan(projects).copyWithoutSecrets())
        fun cursor() = list.lines(80, 20).map { it.replace(Regex("\u001B\\[[0-9;]*m"), "") }.single { it.startsWith("> ") }.substring(4, 7)
        val before = list.picked
        assertEquals("p00", cursor())
        list.scroll(3)
        assertEquals("p03", cursor())
        list.scroll(1000)
        val last = cursor()
        assertTrue(last > "p20", last)
        list.scroll(-1000)
        assertTrue(cursor() < last)
        assertEquals(before, list.picked)
    }

    private fun PackPlan.copyWithoutSecrets() = PackPlan(base, projects, files, emptyFolders, links, emptyList(), notes, outside)

    @Test
    fun `전체를 골라도 비밀 파일은 고르지 않는다`() {
        val list = list()
        list.press("a")
        assertEquals(Picked(emptySet(), emptySet()), list.picked)
        // 하나도 고르지 않으면 넘어가지 않는다
        assertEquals(Screen.Next.CONTINUE, list.press("Enter"))
        assertContains(list.lines(80, 24).joinToString("\n"), "at least one")
        list.press("ㅁ")
        assertEquals(Picked(setOf(blog, shop), emptySet()), list.picked)
        assertEquals(Screen.Next.DONE, list.press("Enter"))
    }

    @Test
    fun `두고 가기로 한 것을 위에 두고 잃을 수 있으면 알린다`() {
        val now = Instant.parse("2026-06-15T12:00:00Z")
        val statuses = listOf(
            ProjectStatus(blog, false, Whereabouts.ONLY_HERE, now, Evidence(lines = 1500, days = 4)),
            ProjectStatus(shop, false, Whereabouts.ONLY_HERE, now - Duration.ofDays(90), Evidence(lines = 20, days = 1)),
        )
        val list = PickList(root, plan(), emptySet(), EnglishPack, Charsets.UTF_8, taking = setOf(blog), advice = Advice(statuses, now))
        fun screen(height: Int = 24) = list.lines(90, height).joinToString("\n").replace(Regex("\u001B\\[[0-9;]*m"), "")
        assertTrue(screen().indexOf("○ shop") in 0 until screen().indexOf("● blog"), screen())
        assertContains(screen(), "1 of the projects left behind could be lost")
        assertFalse("looks" in screen())
        for (height in 6..14) assertTrue(list.lines(90, height).size < height, "$height")
        list.press("r")
        assertContains(screen(), "looks unneeded (1)\n  shop\n")
        assertEquals(Screen.Next.CONTINUE, list.press("Enter"))
        list.press(" ")
        assertEquals(setOf(blog, shop), list.picked.projects)
        assertFalse("could be lost" in screen())
        // 고르는 동안 자리는 바뀌지 않는다
        assertTrue(screen().indexOf("● shop") in 0 until screen().indexOf("● blog"), screen())
    }

    @Test
    fun `프로젝트가 아닌 것은 빼고 시작하고 전체에도 넣지 않는다`() {
        val memo = root.resolve("memo.md")
        val pem = root.resolve("server.pem")
        val plan = plan(listOf(blog, shop, memo, pem)).let { plan ->
            plan.copy(files = plan.files.filter { !it.path.startsWith(pem) }, secrets = plan.secrets + SecretFile(pem, 5, 0, bulk = false), extras = setOf(memo, pem))
        }
        val list = list(plan)
        fun screen() = list.lines(90, 24).joinToString("\n").replace(Regex("\u001B\\[[0-9;]*m"), "")
        assertEquals(Picked(setOf(blog, shop), emptySet()), list.picked)
        assertContains(screen(), "> ○ memo.md")
        assertContains(screen(), "1.0 KB  not a project\n  ○ server.pem")
        list.press("a", "a")
        assertEquals(Picked(setOf(blog, shop), emptySet()), list.picked)
        // 낱개 비밀 파일은 한 줄이고, 그 줄을 고르면 비밀 파일도 고른 것이다
        list.press(" ", "ArrowDown", " ")
        assertEquals(Picked(setOf(blog, shop, memo, pem), setOf(pem)), list.picked)
        assertContains(screen(), "2 of 2 projects")
        assertContains(screen(), "2 other items")
        list.press(" ")
        assertEquals(Picked(setOf(blog, shop, memo), emptySet()), list.picked)
    }

    @Test
    fun `Esc 와 Ctrl C 는 취소한다`() {
        assertEquals(Screen.Next.CANCEL, list().press("Escape"))
        assertEquals(Screen.Next.CANCEL, list().press(KeyboardEvent("c", ctrl = true)))
        assertEquals(Screen.Next.CONTINUE, list().press("c"))
    }

    @Test
    fun `창보다 긴 목록은 고른 줄을 따라 움직이고 넘치지 않는다`() {
        val many = List(50) { root.resolve("project-with-a-long-name-$it") } + listOf(shop)
        val list = list(plan(many))
        for (width in listOf(30, 80)) for (height in listOf(8, 24)) {
            for (move in List(60) { "ArrowDown" } + List(60) { "ArrowUp" }) {
                list.press(move)
                val lines = list.lines(width, height)
                assertTrue(lines.size < height, "$width x $height: ${lines.size}줄")
                assertEquals(1, lines.count { ">" in it })
                assertTrue(lines.all { cellWidth(it.replace(Regex("\u001B\\[[0-9;]*m"), "")) <= width }, lines.joinToString("\n"))
            }
        }
    }

    @Test
    fun `고른 것과 고르지 않은 것의 기호가 다르고 못 쓰는 터미널에서는 바꾼다`() {
        fun screen(charset: Charset) = list(charset = charset).lines(80, 24).joinToString("\n").replace(Regex("\u001B\\[[0-9;]*m"), "")
        assertContains(screen(Charsets.UTF_8), "> ● blog")
        assertContains(screen(Charsets.UTF_8), "      ○ .env")
        assertContains(screen(Charsets.US_ASCII), "> [x] blog")
        assertContains(screen(Charsets.US_ASCII), "      [ ] .env")
    }

    @Test
    fun `키 안내는 한 줄에 쓰고 좁으면 끝내는 키를 함께 다음 줄로 내린다`() {
        fun keys(width: Int) = list().lines(width, 24).map { it.replace(Regex("\u001B\\[[0-9;]*m"), "") }.dropWhile { "↑↓" !in it }
        assertEquals(listOf("  ↑↓ move   Space select   A all   Enter continue   Esc cancel"), keys(78))
        assertEquals(listOf("  ↑↓ move   Space select   A all", "  Enter continue   Esc cancel"), keys(50))
    }

    @Test
    fun `프로젝트 하나뿐이면 고를 것이 없다`() {
        assertTrue(list(plan(listOf(blog)).copy(secrets = emptyList())).trivial)
    }
}
