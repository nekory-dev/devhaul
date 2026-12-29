package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import dev.devhaul.core.git.FakeRepository
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class CheckTest {
    @TempDir
    lateinit var root: Path

    private fun check() = Check().test(listOf(root.resolve("projects").createDirectories().pathString))

    @Test
    fun `잃는 것을 저장소 이름과 함께 보여 준다`() {
        FakeRepository.create(root, "projects/study-board").commit("하나")
        val result = check()
        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "지금 반납하면 잃는 것 1건 (저장소 1개 조사)")
        assertContains(result.stdout, "[위험] study-board  원격 저장소 없음 (커밋 1개)")
        assertContains(result.stdout, "아직 조사하지 않는 것")
    }

    @Test
    fun `조사하지 못한 곳이 있으면 1 로 끝낸다`() {
        root.resolve("projects/broken").createDirectories().resolve(".git").writeText("gitdir: 없는 폴더")
        val result = check()
        assertEquals(1, result.statusCode)
        assertContains(result.stdout, "조사하지 못한 것")
        assertContains(result.stdout, "[실패] broken")
    }

    @Test
    fun `저장소가 없으면 안전하다고 하지 않는다`() {
        val result = check()
        assertEquals(1, result.statusCode)
        assertContains(result.stdout, "Git 저장소나 프로젝트를 찾지 못했다")
    }

    @Test
    fun `없는 폴더는 오류로 끝낸다`() {
        assertEquals(1, Check().test(listOf(root.resolve("none").pathString)).statusCode)
    }
}
