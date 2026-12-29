package dev.devhaul.core.check

import dev.devhaul.core.process.ProcessResult
import dev.devhaul.core.process.runProcess
import java.io.IOException
import java.time.Duration
import java.util.concurrent.TimeoutException

/** @property name 컨테이너나 볼륨 이름 */
data class DockerFinding(val kind: FindingKind, val name: String, val message: String)

/** @property installed docker 명령이 있는지. 없으면 조사하지 않은 것이다 */
data class DockerCheckup(val installed: Boolean, val findings: List<DockerFinding>)

/** [1] 이 컴퓨터의 Docker 에만 있는 데이터 진단. 컨테이너를 켜거나 바꾸지 않음 */
fun checkDocker(): DockerCheckup = checkDocker { args -> runProcess(listOf("docker") + args, TIMEOUT) }

internal fun checkDocker(run: (List<String>) -> ProcessResult): DockerCheckup {
    fun failed(message: String) =
        DockerCheckup(true, listOf(DockerFinding(FindingKind.CHECK_FAILED, "Docker", message)))

    fun lines(vararg args: String): List<String> {
        val result = run(args.toList())
        if (result.exitCode != 0) throw DockerException(result.error.lines().first())
        return result.output.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    return try {
        val host = lines("context", "inspect", "--format", "{{.Endpoints.docker.Host}}").firstOrNull().orEmpty()
        if (!isLocalHost(host)) return failed("다른 컴퓨터의 Docker 에 연결되어 있어 이 컴퓨터의 Docker 를 조사하지 못함")
        val ids = lines("container", "ls", "--all", "--quiet", "--no-trunc")
        val containers =
            if (ids.isEmpty()) emptyList()
            else lines("container", "inspect", "--format", CONTAINER_FORMAT, *ids.toTypedArray()).map(::parseContainer)
        DockerCheckup(true, findDockerData(containers, lines("volume", "ls", "--quiet")))
    } catch (e: IOException) {
        DockerCheckup(installed = false, emptyList())
    } catch (e: TimeoutException) {
        failed("응답이 없어 조사하지 못함. Docker 상태를 확인하고 다시 실행한다")
    } catch (e: DockerException) {
        failed("조사하지 못함. Docker 를 켜고 다시 실행한다 (${e.message})")
    }
}

private class DockerException(message: String) : Exception(message)

/** @property hasFolder 호스트의 폴더를 연결했는지 */
private class Container(
    val name: String,
    val image: String,
    val running: Boolean,
    val volumes: List<String>,
    val hasFolder: Boolean,
)

private fun parseContainer(line: String): Container {
    val fields = line.split('|')
    val mounts = fields.drop(3).map { it.substringBefore('=') to it.substringAfter('=') }
    return Container(
        name = fields[0].removePrefix("/"),
        image = fields[1],
        running = fields[2] == "running",
        volumes = mounts.filter { (type, _) -> type == "volume" }.map { (_, name) -> name },
        hasFolder = mounts.any { (type, _) -> type == "bind" },
    )
}

/**
 * [2] 잃는 데이터 정리
 * - DB 컨테이너는 볼륨과 함께 한 건으로 알림
 * - 남은 볼륨은 이름 있는 것만 하나씩, 이름 없는 것은 개수만 알림
 */
private fun findDockerData(containers: List<Container>, volumes: List<String>): List<DockerFinding> {
    val databases = containers.mapNotNull { container -> databaseName(container.image)?.let { container to it } }
    val databaseVolumes = databases.flatMap { (container, _) -> container.volumes }.toSet()
    val users = containers.flatMap { container -> container.volumes.map { it to container.name } }
        .groupBy({ it.first }, { it.second })
    val (unnamed, named) = volumes
        .filterNot { it in databaseVolumes || it.startsWith(BUILD_CACHE_PREFIX) }
        .partition(UNNAMED_VOLUME::matches)

    return buildList {
        databases.mapTo(this) { (container, database) ->
            DockerFinding(FindingKind.LOCAL_DATABASE, container.name, databaseMessage(container, database))
        }
        named.mapTo(this) { volume ->
            val user = users[volume]?.let { "컨테이너 ${it.joinToString()} 이 사용" } ?: "사용하는 컨테이너 없음"
            DockerFinding(FindingKind.DOCKER_VOLUME, volume, "Docker 볼륨 ($user)")
        }
        if (unnamed.isNotEmpty()) {
            add(DockerFinding(FindingKind.DOCKER_VOLUME, "Docker", "이름 없는 볼륨 ${unnamed.size}개"))
        }
    }
}

private fun databaseMessage(container: Container, database: String): String {
    val state = if (container.running) "실행 중" else "꺼져 있음"
    val place = when {
        container.volumes.isNotEmpty() -> "Docker 볼륨 ${container.volumes.joinToString { if (UNNAMED_VOLUME.matches(it)) "(이름 없음)" else it }}"
        container.hasFolder -> "연결한 폴더"
        else -> "컨테이너 안에만 있음"
    }
    return "$database 데이터 ($state, $place). 파일 복사 대신 덤프로 옮겨야 함"
}

/** [3] 이미지 이름으로 DB 판별. 관리 화면과 모니터링 도구는 제외 */
internal fun databaseName(image: String): String? {
    val name = image.substringBefore('@').substringAfterLast('/').substringBefore(':').lowercase()
    if (TOOL_WORDS.any { it in name }) return null
    return DATABASES.entries.firstOrNull { (word, _) -> word in name }?.value
}

/** [4] Docker 주소가 이 컴퓨터인지 판별 */
internal fun isLocalHost(host: String): Boolean =
    host.startsWith("unix://") || host.startsWith("npipe:////./") || LOCAL_TCP.matches(host)

/** 환경 변수에는 DB 비밀번호가 있으므로 전체 정보를 받지 않고 필요한 항목만 고른다 */
private const val CONTAINER_FORMAT =
    "{{.Name}}|{{.Config.Image}}|{{.State.Status}}{{range .Mounts}}|{{.Type}}={{.Name}}{{end}}"

private const val BUILD_CACHE_PREFIX = "buildx_buildkit_"
private val TIMEOUT = Duration.ofSeconds(20)
private val UNNAMED_VOLUME = Regex("[0-9a-f]{64}")
private val LOCAL_TCP = Regex("""tcp://(localhost|127\.0\.0\.1|\[::1])(:\d+)?/?""")
private val TOOL_WORDS = listOf("exporter", "express", "admin", "insight", "backup")
private val DATABASES = mapOf(
    "mysql" to "MySQL",
    "mariadb" to "MariaDB",
    "postgres" to "PostgreSQL",
    "postgis" to "PostgreSQL",
    "pgvector" to "PostgreSQL",
    "timescale" to "PostgreSQL",
    "mongo" to "MongoDB",
    "redis" to "Redis",
    "valkey" to "Valkey",
    "elasticsearch" to "Elasticsearch",
    "mssql" to "SQL Server",
    "oracle" to "Oracle",
)
