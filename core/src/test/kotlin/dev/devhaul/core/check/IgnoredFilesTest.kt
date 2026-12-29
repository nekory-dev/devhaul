package dev.devhaul.core.check

import dev.devhaul.core.git.FakeRepository
import dev.devhaul.core.git.readWorkingTree
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class IgnoredFilesTest {
    @TempDir
    lateinit var root: Path

    private fun repository(ignore: String, vararg files: String) = FakeRepository.create(root).apply {
        path.resolve(".gitignore").writeText(ignore)
        files.forEach { path.resolve(it).createParentDirectories().writeText("x") }
    }

    private fun check(repository: FakeRepository) = checkIgnoredFiles(repository.path, readWorkingTree(repository.path).ignored)

    private fun entries(repository: FakeRepository) =
        check(repository).flatMap { (it.problem as Problem.IgnoredFiles).entries }

    @Test
    fun `무시하는 파일과 폴더를 저장소마다 한 건으로 알린다`() {
        val repository = repository("CLAUDE.md\n메모/\n*.local\n", "CLAUDE.md", "메모/a.txt", "메모/b.txt", "src/x.local", "src/y.txt")
        assertEquals(1, check(repository).size)
        assertEquals(listOf("CLAUDE.md", "src/x.local", "메모/"), entries(repository))
    }

    @Test
    fun `다시 만들 수 있는 것과 따로 알리는 것은 뺀다`() {
        val ignore = "build/\nnode_modules/\n.idea/\n*.log\n.DS_Store\n.env\ninner/\nempty/\n"
        val repository = repository(ignore, "app/build/a.jar", "node_modules/a/b.js", ".idea/x.xml", "a.log", ".DS_Store", ".env")
        repository.path.resolve("empty").createDirectories()
        FakeRepository.create(root, "shop-api/inner").commit("하나")
        assertEquals(emptyList(), check(repository))
    }

    @Test
    fun `저장소에 적지 않은 개인 규칙도 적용한다`() {
        val repository = repository("", "notes/a.txt")
        repository.path.resolve(".git/info").createDirectories().resolve("exclude").writeText("notes/\n")
        assertEquals(listOf("notes/"), entries(repository))
    }

    @Test
    fun `비슷한 이름을 다시 만들 수 있는 것으로 착각하지 않는다`() {
        listOf("builds/", "my-dist/", "log.txt", "binary/", "outline.md").forEach { assertEquals(false, isRegenerated(it), it) }
        listOf("Build/", "a/dist/x.js", "x.CLASS", "._note.md").forEach { assertEquals(true, isRegenerated(it), it) }
    }
}
