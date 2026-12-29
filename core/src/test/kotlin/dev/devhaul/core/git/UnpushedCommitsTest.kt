package dev.devhaul.core.git

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class UnpushedCommitsTest {
    @TempDir
    lateinit var root: Path

    private fun find(repository: FakeRepository) = findUnpushedCommits(repository.path)

    private fun pushedRepository() = FakeRepository.create(root).addRemote().commit("첫 커밋").apply {
        git("push", "--quiet", "--set-upstream", "origin", "main")
    }

    @Test
    fun `모두 푸시했으면 비어 있다`() {
        assertEquals(UnpushedCommits.NONE, find(pushedRepository()))
    }

    @Test
    fun `푸시한 뒤에 만든 커밋만 센다`() {
        val repository = pushedRepository().commit("둘").commit("셋")
        assertEquals(UnpushedCommits(2, listOf("main")), find(repository))
    }

    @Test
    fun `지금 열려 있지 않은 브랜치와 업스트림 없는 브랜치도 찾는다`() {
        val repository = pushedRepository()
        repository.git("switch", "--quiet", "--create", "feature/결제")
        repository.commit("결제")
        repository.git("switch", "--quiet", "main")
        assertEquals(UnpushedCommits(1, listOf("feature/결제")), find(repository))
    }

    @Test
    fun `여러 브랜치에 있는 같은 커밋은 한 번만 센다`() {
        val repository = pushedRepository().commit("공통")
        repository.git("branch", "copy")
        assertEquals(UnpushedCommits(1, listOf("copy", "main")), find(repository))
    }

    @Test
    fun `다른 이름의 브랜치나 다른 원격으로 푸시했으면 세지 않는다`() {
        val repository = pushedRepository().addRemote("backup").commit("둘")
        repository.git("push", "--quiet", "backup", "main:saved")
        assertEquals(UnpushedCommits.NONE, find(repository))
    }

    @Test
    fun `브랜치 없이 만든 커밋을 찾는다`() {
        val repository = pushedRepository()
        repository.git("switch", "--quiet", "--detach")
        repository.commit("떠 있는 커밋")
        assertEquals(UnpushedCommits(1, emptyList(), detachedHead = true), find(repository))
    }

    @Test
    fun `원격이 없으면 모든 커밋이 푸시하지 않은 것이다`() {
        val repository = FakeRepository.create(root).commit("하나").commit("둘")
        assertEquals(UnpushedCommits(2, listOf("main")), find(repository))
    }

    @Test
    fun `커밋이 없는 저장소는 비어 있다`() {
        assertEquals(UnpushedCommits.NONE, find(FakeRepository.create(root)))
    }

    @Test
    fun `저장소가 아니면 안전하다고 하지 않고 실패한다`() {
        assertFailsWith<GitException> { findUnpushedCommits(root.resolve("plain").createDirectories()) }
    }

    @Test
    fun `저장소 안의 일반 폴더를 바깥 저장소로 착각하지 않는다`() {
        val inner = pushedRepository().commit("둘").path.resolve("src").createDirectories()
        assertFailsWith<GitException> { findUnpushedCommits(inner) }
    }
}
