package dev.devhaul.core.check

import dev.devhaul.core.git.findUntrackedFiles
import java.nio.file.Path
import kotlin.io.path.name

internal enum class SecretKind {
    /** 환경 변수와 Spring 설정 */
    SETTING,

    /** 개인키와 계정 파일 */
    KEY,

    /** 인증서와 개인키를 담는 키 저장소. 앱 서명 키일 수 있다 */
    KEYSTORE,
}

/**
 * [1] 파일 이름으로 비밀 파일 판별
 * - 내용은 읽지 않음. 이름만 보므로 비밀이 아닌 파일도 나올 수 있음
 * - 예시 파일과 다시 만들어지는 debug.keystore 는 제외
 */
internal fun secretKind(fileName: String): SecretKind? {
    val name = fileName.lowercase()
    val extension = name.substringAfterLast('.', "")
    return when {
        name.startsWith("._") || name == "debug.keystore" -> null
        name.split('.', '-', '_').any { it in EXAMPLE_WORDS } -> null
        name == ".envrc" || name.startsWith(".env.") || extension == "env" -> SecretKind.SETTING
        SPRING_SETTING.matches(name) -> SecretKind.SETTING
        extension in KEYSTORE_EXTENSIONS -> SecretKind.KEYSTORE
        extension in KEY_EXTENSIONS || name in KEY_NAMES || SERVICE_ACCOUNT.matches(name) -> SecretKind.KEY
        else -> null
    }
}

/** [2] 저장소에서 Git 에 없는 비밀 파일 찾기 */
internal fun checkSecrets(path: Path): List<Finding> =
    findUntrackedFiles(path, GENERATED_FOLDERS).mapNotNull { file ->
        when (secretKind(file.name)) {
            SecretKind.SETTING -> Finding(FindingKind.SECRET_SETTING, file, "Git 에 없는 설정 파일")
            SecretKind.KEY -> Finding(FindingKind.SECRET_KEY, file, "Git 에 없는 키 파일")
            SecretKind.KEYSTORE ->
                Finding(FindingKind.KEYSTORE, file, "Git 에 없는 키 저장소. 앱 서명 키라면 잃었을 때 앱을 업데이트할 수 없음")
            null -> null
        }
    }

/** 다시 만들 수 있는 폴더. 설정 파일의 복사본과 라이브러리의 시험용 키가 많다 */
private val GENERATED_FOLDERS = setOf("node_modules", ".gradle", "build", "target", ".venv", "venv")

private val EXAMPLE_WORDS = setOf("example", "sample", "template")
private val SPRING_SETTING = Regex("""application([-.].+)?\.(yml|yaml|properties)""")
private val KEYSTORE_EXTENSIONS = setOf("jks", "keystore", "p12", "pfx")
private val KEY_EXTENSIONS = setOf("pem", "key", "p8", "ppk")
private val KEY_NAMES = setOf("id_rsa", "id_ed25519", "id_ecdsa", "credentials.json")
private val SERVICE_ACCOUNT = Regex(""".*service[-_]?account.*\.json""")
