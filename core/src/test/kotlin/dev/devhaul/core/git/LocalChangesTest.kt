package dev.devhaul.core.git

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class LocalChangesTest {
    @TempDir
    lateinit var root: Path

    private fun repository() = FakeRepository.create(root).apply {
        path.resolve("a.txt").writeText("1")
        path.resolve(".gitignore").writeText("ignored/\n")
        git("add", ".")
        commit("첫 커밋")
    }

    @Test
    fun `수정한 파일과 추가하지 않은 파일을 센다`() {
        val repository = repository()
        assertEquals(UncommittedChanges(0, 0), readWorkingTree(repository.path).changes)
        repository.path.resolve("a.txt").writeText("22")
        repository.path.resolve("ignored").createDirectories().resolve("x").writeText("x")
        val folder = repository.path.resolve("새 폴더").createDirectories()
        folder.resolve("하나").writeText("1")
        folder.resolve("둘").writeText("2")
        assertEquals(UncommittedChanges(1, 2), readWorkingTree(repository.path).changes)
    }

    @Test
    fun `stash 를 센다`() {
        val repository = repository()
        assertEquals(0, countStashes(repository.path))
        repeat(2) {
            repository.path.resolve("a.txt").writeText("변경 $it")
            repository.git("stash", "push", "--quiet")
        }
        assertEquals(2, countStashes(repository.path))
    }
}
