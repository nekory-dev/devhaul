package dev.devhaul.core.verify

/** 실패한 까닭으로 보이는 것. */
enum class CauseKind { JDK, COMPILE, SETTING, PROGRAM, WRAPPER, DATABASE, DOCKER, PORT, NETWORK, ENV_FILE }

/** @property names 없는 설정이나 프로그램의 이름, 컴파일되지 않는 파일과 줄 등. 값은 담지 않는다 */
data class Cause(val kind: CauseKind, val names: List<String> = emptyList())

/**
 * [1] 출력에서 새 컴퓨터에 없어서 생긴 까닭 찾기
 * - 짐작이다. 아무것도 맞지 않으면 빈 목록
 * - 출력에는 비밀 값이 섞일 수 있어 설정의 이름만 꺼냄
 */
internal fun findCauses(output: String): List<Cause> {
    val settings = PLACEHOLDER.findAll(output).map { it.groupValues[1] }.distinct().toList()
    val programs = PROGRAM.findAll(output).map { it.groupValues[1] }.distinct().toList()
    val kinds = PATTERNS.filter { (_, pattern) -> pattern.containsMatchIn(output) }.map { it.first }
    val broken = COMPILE_ERROR.findAll(output).map { "${it.groupValues[1]}:${it.groupValues[2]}" }.distinct().take(3).toList()
    return listOf(Cause(CauseKind.COMPILE, broken), Cause(CauseKind.SETTING, settings), Cause(CauseKind.PROGRAM, programs)).filter { it.names.isNotEmpty() } +
        // JDK 가 없어도 Gradle 은 라이브러리를 찾지 못했다고 함께 적는다
        kinds.filterNot { it == CauseKind.NETWORK && (CauseKind.JDK in kinds || REFUSED.containsMatchIn(output)) }.map(::Cause)
}

/** 연결은 됐지만 로그인이나 권한이 없음. 네트워크를 확인하라고 하면 잘못 알려 주는 것 */
private val REFUSED = Regex("""status code:? 40[13]""")

private val PLACEHOLDER = Regex("""Could not resolve placeholder '([\w.\-\[\]]+)""")

/** Kotlin 의 `e: file:///…/A.kt:3:5`, javac 의 `…/A.java:3: error:`, Maven 의 `[ERROR] …/A.java:[3,5]`. 경고는 제외 */
private val COMPILE_ERROR = Regex(
    """^(?=e: |\[ERROR] |.*\.java:\d+: (?!warning|경고)).*?([^/\\\s]+\.(?:kts?|java)):\[?(\d+)""",
    RegexOption.MULTILINE,
)

/** 빌드가 실행하려던 프로그램을 켜지 못함 */
private val PROGRAM = Regex("""(?:starting process 'command '|Cannot run program ")([^'"]+)""")

private val PATTERNS = listOf(
    // *.jar 를 무시하는 저장소에서는 래퍼의 파일이 빠지기 쉽다
    CauseKind.WRAPPER to Regex("""(ClassNotFoundException: |main class )org\.(gradle\.wrapper\.GradleWrapperMain|apache\.maven\.wrapper\.MavenWrapperMain)"""),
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
