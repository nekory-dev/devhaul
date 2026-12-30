package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import dev.devhaul.core.check.Checkup
import dev.devhaul.core.check.DockerCheckup
import dev.devhaul.core.check.DockerFinding
import dev.devhaul.core.check.FailureReason
import dev.devhaul.core.check.Finding
import dev.devhaul.core.check.Problem
import dev.devhaul.core.git.FakeRepository
import dev.devhaul.core.git.UnpushedCommits
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JsonOutputTest {
    @TempDir
    lateinit var root: Path

    /** 이름이 들어갈 수 있는 모든 자리에 secret 을 넣은 결과 */
    private val sensitive: Report
        get() {
            val folder = root.resolve("secret-root")
            val repository = folder.resolve("secret-api")
            val commits = UnpushedCommits(1, listOf("main", "secret-branch"))
            return Report(
                folder,
                Checkup(
                    listOf(folder, repository),
                    listOf(folder.resolve("secret-project")),
                    listOf(
                        Finding(folder, Problem.Stash(1)),
                        Finding(repository, Problem.Unpushed(commits)),
                        Finding(repository.resolve("src/secret.jks"), Problem.Keystore),
                        Finding(repository.resolve(".env"), Problem.SecretSetting),
                        Finding(repository, Problem.IgnoredFiles(listOf("CLAUDE.md", "secret-notes/secret.txt", "secret-dir/"))),
                        Finding(repository, Problem.CheckFailed(FailureReason.GIT_FAILED, "secret-path")),
                    ),
                ),
                DockerCheckup(
                    true,
                    listOf(
                        DockerFinding("secret-db", Problem.LocalDatabase("MySQL", true, listOf("secret-data"))),
                        DockerFinding("secret-files", Problem.DockerVolume(listOf("secret-web"))),
                        DockerFinding(null, Problem.UnnamedVolumes(1)),
                    ),
                ),
            )
        }

    private fun parse(report: Report) = Json.parseToJsonElement(renderJson(report, "1.0")).jsonObject

    private fun JsonObject.findings() = getValue("findings").jsonArray.map { it.jsonObject }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    @Test
    fun `찾은 것을 정해진 형식으로 내보낸다`() {
        val document = parse(sensitive)
        assertEquals("1", document.text("formatVersion"))
        assertEquals("false", document.text("complete"))
        val findings = document.findings()
        assertEquals(listOf(".", "secret-api", "secret-api/src/secret.jks"), findings.take(3).map { it.text("path") })
        assertEquals("unpushed_commits", findings[1].text("kind"))
        assertEquals("danger", findings[1].text("severity"))
        assertEquals(
            Json.parseToJsonElement("""{"commits":1,"branches":["main","secret-branch"],"detachedHead":false}"""),
            findings[1]["details"],
        )
        assertEquals("docker", findings.last().text("source"))
        assertEquals(JsonNull, findings.last()["name"])
        assertTrue(document.getValue("notChecked").jsonArray.isNotEmpty())
    }

    @Test
    fun `조사한 폴더의 전체 경로를 넣지 않는다`() {
        assertFalse("secret-root" in renderJson(sensitive, "1.0"))
    }

    @Test
    fun `한글과 이모지가 인코딩과 관계없이 살아남는다`() {
        val report = Report(
            root,
            Checkup(emptyList(), listOf(root), listOf(Finding(root.resolve("결제 🐢"), Problem.ProjectWithoutGit))),
            DockerCheckup(true, listOf(DockerFinding("따옴표 \"1\"", Problem.DockerVolume(emptyList())))),
        )
        assertTrue(renderJson(report, "1.0").all { it.code < 128 })
        val (file, docker) = parse(report).findings()
        assertEquals("결제 🐢", file.text("path"))
        assertEquals("따옴표 \"1\"", docker.text("name"))
    }

    @Test
    fun `이름을 가리면 어느 출력에도 원래 이름이 없다`() {
        val redacted = Redactor().redact(sensitive)
        assertFalse("secret-" in renderJson(redacted, "1.0").replace("secrets_outside", ""))
        assertFalse("secret.txt" in renderJson(redacted, "1.0"))
        assertFalse("secret.jks" in renderJson(redacted, "1.0"))
        val findings = parse(redacted).findings()
        assertEquals(listOf(".", "name-1", "name-1/src/name-3", "name-1/.env"), findings.take(4).map { it.text("path") })
        assertEquals("""["main","branch-1"]""", findings[1].getValue("details").jsonObject["branches"].toString())
        val entries = findings[4].getValue("details").jsonObject["entries"].toString()
        assertTrue(Regex("""\["CLAUDE.md","name-\d+/name-\d+","name-\d+/"]""").matches(entries), entries)
    }

    @Test
    fun `명령에서 JSON 과 이름 가리기를 함께 쓴다`() {
        FakeRepository.create(root, "acme/acme-api").commit("one")
        root.resolve("acme/acme-shop").createDirectories().resolve("pom.xml").writeText("x")
        val command = { Check(Korean, Charsets.UTF_8) { DockerCheckup(false, emptyList()) } }
        val folder = root.resolve("acme").pathString

        val result = command().test(listOf("--json", "--redact", folder))
        assertEquals(0, result.statusCode)
        assertEquals(2, Json.parseToJsonElement(result.stdout).jsonObject.findings().size)
        assertFalse("acme" in result.stdout)

        val text = command().test(listOf("--redact", folder)).stdout
        assertContains(text, "name-1\n  ● 원격 저장소 없음")
        assertFalse("acme" in text)
    }

    @Test
    fun `조사한 폴더가 저장소여도 이름을 가린다`() {
        val repository = FakeRepository.create(root, "acme-api").commit("one")
        val text = Check(English, Charsets.UTF_8) { DockerCheckup(false, emptyList()) }.test(listOf("--redact", repository.path.pathString)).stdout
        assertContains(text, "folder\n  ● No remote repository")
        assertFalse("acme" in text)
    }

    @Test
    fun `조사하지 않은 폴더를 알리고 이름을 가린다`() {
        val report = Report(root, Checkup(emptyList(), emptyList(), emptyList(), skipped = listOf(root.resolve("acme-tool"))), DockerCheckup(false, emptyList()))
        assertEquals("acme-tool", parse(report).getValue("skipped").jsonArray.single().jsonPrimitive.content)
        assertEquals("name-1", parse(Redactor().redact(report)).getValue("skipped").jsonArray.single().jsonPrimitive.content)
    }

    @Test
    fun `저장소가 없어도 JSON 을 내보내고 1 로 끝낸다`() {
        val result = Check(English) { DockerCheckup(false, emptyList()) }.test(listOf("--json", root.pathString))
        assertEquals(1, result.statusCode)
        assertEquals("0", Json.parseToJsonElement(result.stdout).jsonObject.text("repositories"))
    }
}
