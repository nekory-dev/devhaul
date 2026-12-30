package dev.devhaul.cli

import dev.devhaul.core.check.Problem
import dev.devhaul.core.check.Severity
import java.util.Locale

/** 화면에 보여 주는 모든 문장. 언어를 더할 때는 이 인터페이스를 구현하고 [messagesFor] 에 등록한다. */
interface Messages {
    val appHelp: String
    val installed: String
    val checkHelp: String
    val folderHelp: String
    val jsonHelp: String
    val redactHelp: String
    val unsupportedSystem: String
    val localeWarning: String
    val pack: PackMessages
    val unpack: UnpackMessages
    val tools: ToolMessages
    val verify: VerifyMessages
    val transfer: TransferMessages

    val nothingFound: String
    fun noLosses(repositories: Int): String
    fun losses(count: Int, repositories: Int): String
    fun failures(count: Int): String

    /** 결과 끝에 붙이는 조사 범위와 한계 */
    val limits: List<String>
    val dockerNotFound: String

    fun label(severity: Severity): String
    fun describe(problem: Problem): String

    /** 같은 문제가 있는 곳의 수 */
    fun places(count: Int): String
}

/**
 * [1] 사용할 언어 결정
 * - `DEVHAUL_LANG` 환경 변수, 운영체제의 표시 언어 순서
 * - 지원하지 않는 언어는 영어
 */
fun messagesFor(
    override: String? = System.getenv("DEVHAUL_LANG"),
    system: Locale = Locale.getDefault(Locale.Category.DISPLAY),
): Messages {
    val language = override?.takeIf { it.isNotBlank() }?.lowercase()?.split('_', '-', '.')?.first() ?: system.language
    return if (language == "ko") Korean else English
}
