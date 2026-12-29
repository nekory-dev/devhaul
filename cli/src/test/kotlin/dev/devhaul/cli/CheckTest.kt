package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import dev.devhaul.core.check.DockerCheckup
import dev.devhaul.core.check.DockerFinding
import dev.devhaul.core.check.FailureReason
import dev.devhaul.core.check.Problem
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

    private val noDocker = DockerCheckup(installed = false, emptyList())

    private fun check(docker: DockerCheckup = noDocker, messages: Messages = Korean) =
        Check(messages) { docker }.test(listOf(root.resolve("projects").createDirectories().pathString))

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
        assertEquals(1, Check(English) { noDocker }.test(listOf(root.resolve("none").pathString)).statusCode)
    }

    @Test
    fun `Docker 결과를 함께 보여 준다`() {
        FakeRepository.create(root, "projects/study-board").commit("하나")
        val result = check(DockerCheckup(true, listOf(DockerFinding("shop-mysql", Problem.LocalDatabase("MySQL", running = true)))))
        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "잃는 것 2건")
        assertContains(result.stdout, "[주의] shop-mysql   MySQL 데이터")
    }

    @Test
    fun `Docker 를 조사하지 못했으면 알린다`() {
        FakeRepository.create(root, "projects/study-board")
        assertContains(check().stdout, "Docker 는 조사하지 않았다")
        val failed = check(DockerCheckup(true, listOf(DockerFinding(null, Problem.CheckFailed(FailureReason.DOCKER_FAILED, "cause")))))
        assertEquals(1, failed.statusCode)
        assertContains(failed.stdout, "[실패] Docker  조사하지 못함. Docker 를 켜고 다시 실행한다 (cause)")
    }

    @Test
    fun `같은 문제가 세 곳 이상이면 묶고 하나뿐인 문제를 먼저 보여 준다`() {
        listOf("a", "b", "c").forEach { root.resolve("projects/$it").createDirectories().resolve("pom.xml").writeText("") }
        FakeRepository.create(root, "projects/study-board").commit("하나")
        val lines = check().stdout.lines()
        assertEquals("지금 반납하면 잃는 것 4건 (저장소 1개 조사)", lines[0])
        assertEquals("[위험] study-board  원격 저장소 없음 (커밋 1개)", lines[2])
        assertEquals("[위험] Git 저장소가 아닌 프로젝트 (3곳)", lines[3])
        assertEquals("    a, b, c", lines[4])
    }

    @Test
    fun `두 곳이면 묶지 않는다`() {
        listOf("a", "b").forEach { root.resolve("projects/$it").createDirectories().resolve("pom.xml").writeText("") }
        assertEquals(listOf("[위험] a  Git 저장소가 아닌 프로젝트", "[위험] b  Git 저장소가 아닌 프로젝트"), check().stdout.lines().subList(2, 4))
    }

    @Test
    fun `줄여 쓴 문장이 같아도 내용이 다르면 묶지 않는다`() {
        FakeRepository.create(root, "projects/study-board")
        val findings = listOf("x", "y", "z").map { DockerFinding(it, Problem.IgnoredFiles(List(5) { n -> "f$n" } + it)) }
        val lines = check(DockerCheckup(true, findings)).stdout.lines()
        assertEquals(3, lines.count { "f4 외 1개" in it })
    }

    @Test
    fun `모은 이름이 길면 이름 사이에서 줄을 바꾼다`() {
        assertEquals(listOf("aaaa, bbbb,", "cccc"), wrap(listOf("aaaa", "bbbb", "cccc"), width = 12))
        assertEquals(listOf("long-name,", "b"), wrap(listOf("long-name", "b"), width = 5))
    }

    @Test
    fun `영어로 보여 준다`() {
        FakeRepository.create(root, "projects/study-board").commit("one")
        val docker = DockerCheckup(true, listOf(DockerFinding("shop-mysql", Problem.LocalDatabase("MySQL", true, listOf("shop-data")))))
        val lines = check(docker, English).stdout.lines()
        assertEquals("You would lose 2 things if you gave up this computer now (checked 1 repository)", lines[0])
        assertEquals("[DANGER]  study-board  no remote repository (1 commit)", lines[2])
        assertEquals(
            "[CAUTION] shop-mysql   MySQL data (running, Docker volume shop-data). Move it with a dump, not by copying files",
            lines[3],
        )
    }
}
