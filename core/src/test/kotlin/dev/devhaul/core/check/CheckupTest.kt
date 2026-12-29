package dev.devhaul.core.check

import dev.devhaul.core.git.FakeRepository
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CheckupTest {
    @TempDir
    lateinit var root: Path

    private val projects get() = root.resolve("projects").createDirectories()

    private fun kinds() = checkUp(projects).findings.map { it.path.fileName.toString() to it.kind }

    @Test
    fun `여러 저장소의 문제를 모두 찾는다`() {
        FakeRepository.create(root, "projects/a-local").commit("하나")
        FakeRepository.create(root, "projects/group/b-pushed").addRemote("b").commit("하나").apply {
            git("push", "--quiet", "b", "main")
            commit("둘")
            path.resolve("new.txt").writeText("x")
            git("stash", "push", "--quiet", "--include-untracked")
            path.resolve("new.txt").writeText("y")
        }
        assertEquals(
            listOf(
                "a-local" to FindingKind.NO_REMOTE,
                "b-pushed" to FindingKind.UNPUSHED_COMMITS,
                "b-pushed" to FindingKind.FOLDER_REMOTE,
                "b-pushed" to FindingKind.UNCOMMITTED_CHANGES,
                "b-pushed" to FindingKind.STASH,
            ),
            kinds(),
        )
    }

    @Test
    fun `저장소 안의 저장소는 찾고 node_modules 는 건너뛴다`() {
        FakeRepository.create(root, "projects/outer")
        FakeRepository.create(root, "projects/outer/inner")
        FakeRepository.create(root, "projects/outer/node_modules/lib")
        assertEquals(listOf("outer", "inner"), checkUp(projects).repositories.map { it.fileName.toString() })
    }

    @Test
    fun `커밋도 파일도 없는 저장소에는 잃을 것이 없다`() {
        FakeRepository.create(root, "projects/empty")
        assertEquals(emptyList(), kinds())
        assertTrue(checkUp(projects).complete)
    }

    @Test
    fun `깨진 저장소를 실패로 알리고 나머지를 계속 조사한다`() {
        projects.resolve("a-broken").createDirectories().resolve(".git").writeText("gitdir: 없는 폴더")
        FakeRepository.create(root, "projects/b-local").commit("하나")
        val checkup = checkUp(projects)
        assertFalse(checkup.complete)
        assertEquals(setOf("a-broken" to FindingKind.CHECK_FAILED, "b-local" to FindingKind.NO_REMOTE), kinds().toSet())
    }
}
