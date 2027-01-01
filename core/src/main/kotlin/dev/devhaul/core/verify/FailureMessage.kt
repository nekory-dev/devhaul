package dev.devhaul.core.verify

private const val MAX_LINES = 6

/**
 * [1] 빌드 도구나 앱이 실패한 까닭으로 남긴 말. 찾지 못하면 빈 목록
 * - 전체 출력이 아니라 까닭을 적는 자리만 꺼냄
 * - 비밀로 보이는 값은 가림. 모양으로 찾으므로 다 가리지는 못함
 */
internal fun findMessage(output: String, step: Step): List<String> {
    val text = output.replace(ANSI, "").replace("\r\n", "\n")
    val lines = (SPRING.find(text) ?: GRADLE.find(text))?.groupValues?.get(1)?.lines()
        ?: text.lines().filter { it.startsWith("[ERROR] ") }.map { it.removePrefix("[ERROR] ") }
            .takeWhile { !it.startsWith("To see the full stack trace") }.ifEmpty { null }
        ?: lastWords(text, step)
    val said = lines.map { hideSecrets(it.trim().removePrefix("> ")) }.filter { it.isNotBlank() && !it.startsWith("For more information") }.distinct()
    // 길면 처음 한 줄과, 가장 안쪽의 까닭이 적힌 끝부분만 남긴다
    return if (said.size <= MAX_LINES) said else said.take(1) + said.takeLast(MAX_LINES - 1)
}

/** 정해진 자리가 없을 때. 앱의 기록에는 무엇이든 있을 수 있어 오류로 시작하는 줄만 꺼냄 */
private fun lastWords(text: String, step: Step): List<String> {
    val lines = text.lines().filterNot { it.isBlank() || STACK.containsMatchIn(it) }
    if (step != Step.START) return lines.takeLast(3)
    val errors = lines.filter { ERROR.containsMatchIn(it) }
    return (errors.take(1) + errors.takeLast(1)).distinct()
}

/** [2] 비밀로 보이는 값을 가림 */
internal fun hideSecrets(text: String): String = SECRETS.fold(text) { left, (pattern, replacement) -> left.replace(pattern, replacement) }

private val SECRETS = listOf(
    // 주소에 든 계정과 물음표 뒤의 값
    Regex("""://[^/\s@]+@""") to "://***@",
    Regex("""(://[^\s?'"]+\?)[^\s'"]+""") to "$1***",
    Regex("""(?i)\b(bearer|basic)\s+(?=\S*\d)[\w+/.=-]{8,}""") to "$1 ***",
    Regex("""(?i)([\w.-]*(?:password|passwd|pwd|secret|token|api[-_]?key|access[-_]?key|private[-_]?key|credential)[\w.-]*["']?\s*[=:]\s*)("[^"]*"|'[^']*'|[^\s,;)\]}]+)""") to "$1***",
    Regex("""\b(gh[pousr]_\w{20,}|github_pat_\w{20,}|glpat-[\w-]{16,}|AKIA[0-9A-Z]{16}|eyJ[\w-]+\.[\w-]+(\.[\w-]+)?)""") to "***",
    // 이름이 붙지 않은 긴 무작위 값
    Regex("""(?<![\w-])(?=[\w-]*\d)(?=[\w-]*[a-z])(?=[\w-]*[A-Z])[\w-]{32,}(?![\w-])""") to "***",
)

private val ANSI = Regex("\u001B\\[[0-9;]*[A-Za-z]")
private val GRADLE = Regex("""\* What went wrong:\n(.*?)(?:\n\* |\z)""", RegexOption.DOT_MATCHES_ALL)
private val SPRING = Regex("""APPLICATION FAILED TO START.*?Description:\n(.*?)(?:\n\s*Action:|\z)""", RegexOption.DOT_MATCHES_ALL)
private val STACK = Regex("""^\s*(at |\.\.\. \d+ )""")
private val ERROR = Regex("""^(Exception in thread|Caused by:|Error:)""")
