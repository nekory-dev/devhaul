package dev.devhaul.core.check

import dev.devhaul.core.git.FakeRepository
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.relativeTo
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class ProjectWithoutGitTest {
    @TempDir
    lateinit var root: Path

    private fun write(vararg names: String) =
        names.forEach { root.resolve(it).createParentDirectories().writeText("x") }

    private fun name(path: Path) = path.relativeTo(root).invariantSeparatorsPathString

    private fun projects(from: Path = root) = checkUp(from).projects.map(::name)

    @Test
    fun `저장소가 아닌 프로젝트의 가장 바깥 폴더만 알린다`() {
        write("a/settings.gradle.kts", "a/module/build.gradle.kts", "group/b/package.json", "메모/note.txt")
        assertEquals(listOf("a", "group/b"), projects())
    }

    @Test
    fun `빌드 파일이 없어도 env 파일이 있으면 알린다`() {
        write("script/.env", "script/run.py")
        assertEquals(
            listOf("script" to FindingKind.PROJECT_WITHOUT_GIT, "script/.env" to FindingKind.SECRET_SETTING),
            checkUp(root).findings.map { name(it.path) to it.kind },
        )
    }

    @Test
    fun `저장소 안의 프로젝트는 알리지 않고 그다음 폴더는 계속 찾는다`() {
        FakeRepository.create(root, "a-repo")
        write("a-repo/build.gradle", "a-repo/module/pom.xml", "b/pom.xml")
        assertEquals(listOf("b"), projects())
        assertEquals(emptyList(), projects(root.resolve("a-repo/module")), "저장소 안쪽에서 시작해도 착각하지 않는다")
    }

    @Test
    fun `프로젝트 안의 저장소도 조사한다`() {
        write("workspace/package.json")
        FakeRepository.create(root, "workspace/api").commit("하나")
        val checkup = checkUp(root)
        assertEquals(listOf("workspace"), checkup.projects.map(::name))
        assertEquals(listOf("workspace/api"), checkup.repositories.map(::name))
    }

    @Test
    fun `숨김 폴더와 다시 만들 수 있는 폴더는 프로젝트로 보지 않는다`() {
        write(".vscode/extensions/x/package.json", "node_modules/x/package.json", "build/x/pom.xml", "z/pom.xml")
        assertEquals(listOf("z"), projects())
    }

    @Test
    fun `비밀 파일을 함께 알리고 평범한 Spring 설정은 뺀다`() {
        write("a/pom.xml", "a/.env", "a/build/.env", "a/src/application.yml", "a/src/application-local.yml", "a/up.jks")
        FakeRepository.create(root, "a/inner").commit("하나")
        write("a/inner/.env")
        assertEquals(
            listOf(
                "a" to FindingKind.PROJECT_WITHOUT_GIT,
                "a/.env" to FindingKind.SECRET_SETTING,
                "a/inner" to FindingKind.NO_REMOTE,
                "a/inner" to FindingKind.UNCOMMITTED_CHANGES,
                "a/inner/.env" to FindingKind.SECRET_SETTING,
                "a/src/application-local.yml" to FindingKind.SECRET_SETTING,
                "a/up.jks" to FindingKind.KEYSTORE,
            ),
            checkUp(root).findings.map { name(it.path) to it.kind }.sortedBy { it.first },
        )
    }

    @Test
    fun `여러 저장소를 동시에 조사해도 순서가 같다`() {
        val names = (10..29).map { "r$it" }
        names.forEach { FakeRepository.create(root, it).commit("하나") }
        assertEquals(names, checkUp(root).findings.map { name(it.path) })
    }
}
