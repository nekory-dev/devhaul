package dev.devhaul.core.check

import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.git.FakeRepository
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SkippedFoldersTest {
    @TempDir
    lateinit var temp: Path

    private lateinit var home: Path

    @BeforeTest
    fun setUp() {
        home = temp.toRealPath().resolve("home").createDirectories()
    }

    private fun project(name: String) = home.resolve(name).createDirectories().apply { resolve("package.json").writeText("{}") }

    @Test
    fun `앱 데이터에는 들어가지 않고 알린다`() {
        val mine = project("mine")
        project("AppData/Local/app")
        FakeRepository.create(home, "AppData/Local/repo")
        val search = searchRepositories(home, systemFolders(home, home.resolve("none"), OperatingSystem.WINDOWS))
        assertEquals(listOf(mine), search.outermost)
        assertEquals(listOf(home.resolve("AppData")), search.skipped)
    }

    @Test
    fun `앱 데이터 안을 직접 지정하면 조사한다`() {
        val app = project("AppData/Local/app")
        val folders = systemFolders(home, home.resolve("none"), OperatingSystem.WINDOWS)
        assertEquals(listOf(app), searchRepositories(home.resolve("AppData/Local"), folders).outermost)
        assertEquals(listOf(app), searchRepositories(home.resolve("AppData"), folders).outermost)
    }

    @Test
    fun `설치된 프로그램의 플러그인은 프로젝트가 아니다`() {
        listOf("ide/plugins/js", "sdk/lib/x", "tool/lib/y", "Mac.app/Contents/z").forEach(::project)
        home.resolve("ide/product-info.json").writeText("{}")
        home.resolve("sdk/uninstaller.exe").writeText("")
        home.resolve("tool/unins000.exe").writeText("")
        val search = searchRepositories(home, emptySet())
        assertEquals(emptyList(), search.outermost)
        assertEquals(listOf("Mac.app", "ide", "sdk", "tool").map(home::resolve).sorted(), search.skipped)
    }

    @Test
    fun `제거 프로그램이 있어도 저장소와 프로젝트는 조사한다`() {
        val repository = FakeRepository.create(home, "installer").path
        val project = project("app")
        listOf(repository, project).forEach { it.resolve("uninstall.exe").writeText("") }
        val search = searchRepositories(home, emptySet())
        assertEquals(listOf(project, repository), search.outermost)
        assertEquals(emptyList(), search.skipped)
    }

    @Test
    fun `읽지 못한 저장소는 한 번만 알린다`() {
        home.resolve("broken").createDirectories().resolve(".git").writeText("gitdir: none")
        assertEquals(1, checkUp(home).findings.size)
    }
}
