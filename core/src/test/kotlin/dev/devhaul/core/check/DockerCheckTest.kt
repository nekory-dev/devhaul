package dev.devhaul.core.check

import dev.devhaul.core.process.ProcessResult
import java.io.IOException
import java.util.concurrent.TimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DockerCheckTest {
    private val unnamed = "0123456789abcdef".repeat(4)

    /** docker 명령의 답을 흉내 낸다 */
    private fun check(
        containers: List<String> = emptyList(),
        volumes: List<String> = emptyList(),
        host: String = "unix:///var/run/docker.sock",
    ) = checkDocker { args ->
        val output = when (args.take(2)) {
            listOf("context", "inspect") -> listOf(host)
            listOf("container", "ls") -> containers.indices.map { "id$it" }
            listOf("container", "inspect") -> containers
            listOf("volume", "ls") -> volumes
            else -> error("예상하지 못한 명령: $args")
        }
        ProcessResult(0, output.joinToString("\n"))
    }

    @Test
    fun `DB 컨테이너와 볼륨을 한 건으로 알린다`() {
        val finding = check(listOf("/shop-mysql|mysql:8.4|running|volume=shop-data"), listOf("shop-data")).findings.single()
        assertEquals(FindingKind.LOCAL_DATABASE, finding.kind)
        assertEquals("shop-mysql", finding.name)
        assertEquals(Problem.LocalDatabase("MySQL", running = true, volumes = listOf("shop-data")), finding.problem)
    }

    @Test
    fun `꺼진 DB 와 폴더를 연결한 DB 와 볼륨 없는 DB 도 알린다`() {
        val problems = check(
            listOf("/a|postgres:18|exited|volume=$unnamed", "/b|redis|running|bind=", "/c|mongo|created"),
            listOf(unnamed),
        ).findings.map { it.problem }
        assertEquals(
            listOf(
                Problem.LocalDatabase("PostgreSQL", running = false, unnamedVolumes = 1),
                Problem.LocalDatabase("Redis", running = true, usesFolder = true),
                Problem.LocalDatabase("MongoDB", running = false),
            ),
            problems,
        )
    }

    @Test
    fun `DB 가 아닌 볼륨도 알리고 빌드 캐시는 뺀다`() {
        val findings = check(
            listOf("/web|nginx|running|volume=uploads"),
            listOf("uploads", "old", unnamed, "buildx_buildkit_x0_state"),
        ).findings
        assertEquals(
            listOf(
                "uploads" to Problem.DockerVolume(listOf("web")),
                "old" to Problem.DockerVolume(emptyList()),
                "Docker" to Problem.UnnamedVolumes(1),
            ),
            findings.map { it.name to it.problem },
        )
    }

    @Test
    fun `데이터가 없으면 비어 있다`() {
        assertEquals(DockerCheckup(true, emptyList()), check(listOf("/hello|hello-world|exited")))
    }

    @Test
    fun `이미지 이름으로 DB 를 구분한다`() {
        val images = mapOf(
            "mysql" to "MySQL",
            "bitnami/postgresql:17" to "PostgreSQL",
            "registry.example.com:5000/team/mariadb@sha256:00" to "MariaDB",
            "postgis/postgis:17" to "PostgreSQL",
            "prom/mysqld-exporter" to null,
            "mongo-express" to null,
            "mysql/app:1" to null,
        )
        images.forEach { (image, database) -> assertEquals(database, databaseName(image), image) }
    }

    @Test
    fun `다른 컴퓨터의 Docker 를 이 컴퓨터의 것으로 알리지 않는다`() {
        val finding = check(volumes = listOf("remote-data"), host = "ssh://user@server").findings.single()
        assertEquals(FindingKind.CHECK_FAILED, finding.kind)
        assertTrue(isLocalHost("npipe:////./pipe/dockerDesktopLinuxEngine") && isLocalHost("tcp://localhost:2375"))
        assertFalse(isLocalHost("tcp://10.0.0.1:2375") || isLocalHost("tcp://localhost.example.com:2375") || isLocalHost(""))
    }

    @Test
    fun `설치하지 않은 것과 꺼진 것과 응답 없는 것을 구분한다`() {
        assertEquals(DockerCheckup(false, emptyList()), checkDocker { throw IOException() })
        val stopped = checkDocker { ProcessResult(1, "", "Cannot connect to the Docker daemon") }
        assertEquals(
            Problem.CheckFailed(FailureReason.DOCKER_FAILED, "Cannot connect to the Docker daemon"),
            stopped.findings.single().problem,
        )
        assertEquals(FindingKind.CHECK_FAILED, checkDocker { throw TimeoutException() }.findings.single().kind)
    }

    @Test
    fun `컨테이너의 환경 변수를 요청하지 않는다`() {
        val formats = mutableListOf<String>()
        checkDocker { args ->
            formats += args.dropWhile { it != "--format" }.drop(1).take(1)
            ProcessResult(0, if ("ls" in args) "id" else if (args[0] == "context") "unix:///x" else "/a|b|running")
        }
        assertEquals(2, formats.size)
        assertTrue(formats.none { "Env" in it || "json" in it || it == "{{.}}" })
    }
}
