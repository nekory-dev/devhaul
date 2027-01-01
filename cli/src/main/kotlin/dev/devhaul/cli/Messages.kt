package dev.devhaul.cli

import dev.devhaul.core.check.CheckProgress
import dev.devhaul.core.check.FindingKind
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
    val update: UpdateMessages

    /** 명령에 `--` 를 붙였을 때 */
    fun commandWithDashes(command: String): String

    val allHelp: String
    fun progress(progress: CheckProgress): String
    val checkingDocker: String

    val nothingFound: String
    fun noLosses(repositories: Int): String
    val losses: String
    fun checked(repositories: Int): String
    fun failures(count: Int): String
    fun moreCautions(count: Int): String
    fun more(count: Int): String
    fun skipped(folders: String): String
    val nextStep: String

    /** 결과 끝에 붙이는 조사 범위와 한계 */
    val limits: List<String>
    val dockerNotFound: String

    fun label(severity: Severity): String

    /** 결과를 둘러보는 화면 */
    fun group(group: CheckGroup): String
    fun groupHelp(group: CheckGroup): String
    fun projectCount(count: Int): String
    fun itemCount(count: Int): String
    val detailsKey: String
    val finishKey: String
    val seeAgain: String

    /** 문제를 짧게. 수와 이름은 [detail] 에 둔다 */
    fun title(problem: Problem): String

    /** 덧붙일 내용. 없으면 빈 글 */
    fun detail(problem: Problem): String

    /** 이 종류의 문제가 있을 때 한 번만 알릴 것 */
    fun advice(kind: FindingKind): String?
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
