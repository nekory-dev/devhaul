package dev.devhaul.core.verify

/** 실패한 까닭으로 보이는 것. */
enum class CauseKind { JDK, SETTING, DATABASE, DOCKER, PORT, NETWORK, ENV_FILE }

/** @property names 없는 설정의 이름 등. 값은 담지 않는다 */
data class Cause(val kind: CauseKind, val names: List<String> = emptyList())

/**
 * [1] 출력에서 새 컴퓨터에 없어서 생긴 까닭 찾기
 * - 짐작이다. 아무것도 맞지 않으면 빈 목록
 * - 출력에는 비밀 값이 섞일 수 있어 설정의 이름만 꺼냄
 */
internal fun findCauses(output: String): List<Cause> {
    val settings = PLACEHOLDER.findAll(output).map { it.groupValues[1] }.distinct().toList()
    val kinds = PATTERNS.filter { (_, pattern) -> pattern.containsMatchIn(output) }.map { it.first }
    return listOfNotNull(settings.takeIf { it.isNotEmpty() }?.let { Cause(CauseKind.SETTING, it) }) +
        // JDK 가 없어도 Gradle 은 라이브러리를 찾지 못했다고 함께 적는다
        kinds.filterNot { it == CauseKind.NETWORK && CauseKind.JDK in kinds }.map(::Cause)
}

private val PLACEHOLDER = Regex("""Could not resolve placeholder '([\w.\-\[\]]+)""")

private val PATTERNS = listOf(
    CauseKind.JDK to Regex(
        "Cannot find a Java installation|No matching toolchains found|No locally installed toolchains|JAVA_HOME is (not set|set to an invalid)|" +
            """Unsupported class file major version|release version \d+ not supported|invalid (target|source) release|UnsupportedClassVersionError|""" +
            """requires (at least )?(Java|JVM) (runtime version )?\d+""",
    ),
    CauseKind.DATABASE to Regex(
        "Communications link failure|Failed to configure a DataSource|Unable to obtain (isolated )?(JDBC )?[Cc]onnection|JDBCConnectionException|" +
            "Unknown database|Access denied for user|password authentication failed|PSQLException|RedisConnectionFailureException|MongoSocketOpenException",
    ),
    CauseKind.DOCKER to Regex("Could not find a valid Docker environment|Cannot connect to the Docker daemon"),
    CauseKind.PORT to Regex("""Port \d+ was already in use|Address already in use"""),
    CauseKind.NETWORK to Regex("Could not resolve all (files|dependencies|artifacts)|UnknownHostException|Could not transfer artifact"),
)
