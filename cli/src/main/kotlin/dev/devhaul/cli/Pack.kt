package dev.devhaul.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import java.nio.charset.Charset
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.io.path.pathString

/**
 * 프로젝트를 암호화한 묶음으로 만든다.
 * - 저장할 폴더를 `--to` 로 받지 않았으면 묻는다. `--preview` 이거나 물을 수 없으면 미리보기만 한다
 * - 비밀 파일은 사용자가 고른 것만 묶는다
 * - 묶으려던 것을 하나라도 못 묶었으면 1 로 끝낸다
 */
class Pack(
    messages: Messages,
    input: UserInput = ConsoleInput,
    charset: Charset = System.out.charset(),
) : PackingCommand("pack", messages, input, charset) {
    private val to by option("--to", help = text.toHelp).path(mustExist = true, canBeFile = false)
    private val preview by option("--preview", help = text.previewHelp).flag()

    override fun help(context: Context) = text.help

    override fun run() {
        val previewOnly = preview || to == null && !input.interactive
        val selection = select(pick = !previewOnly)
        if (previewOnly) {
            say(text.preview)
            if (selection.lost) throw ProgramResult(1)
            return
        }
        confirmSecrets(selection)
        val folder = to ?: askFolder(selection)
        val result = pack(selection, bundlePath(folder), askPassword())
        echo(text.done(result.bundle.pathString, result.files, formatSize(result.bundleSize)))
        say(text.keepPassword)
        if (selection.lost || result.unreadable.isNotEmpty()) throw ProgramResult(1)
    }

    /**
     * [1] 저장할 폴더 묻기
     * - 지울 컴퓨터에 남겨 두기 쉬우므로 기본값을 정해 주지 않음
     * - 쓸 수 없는 폴더는 비밀번호를 받기 전에 알림
     */
    private fun askFolder(selection: Selection): Path {
        while (true) {
            val typed = input.line("${text.askFolder}\n> ")
            if (typed.isNullOrBlank()) stop(text.cancelled)
            val folder = typedFolder(typed)?.takeIf { it.isDirectory() }?.toRealPath()
            val project = folder?.let { selection.plan.projects.firstOrNull(it::startsWith) }
            when {
                folder == null -> say("${text.noFolder}\n")
                project != null -> say("${text.destinationInside(displayName(selection.root, project))}\n")
                else -> return folder
            }
        }
    }

    /**
     * [2] 비밀번호 받기
     * - 쓸 수 없거나 두 번 입력한 것이 다르면 다시 물음. 고른 것을 잃지 않기 위해서임
     * - 터미널이 아니면 표준 입력의 첫 줄을 한 번만 읽음. 명령줄 인자는 다른 프로그램이 볼 수 있어 쓰지 않음
     */
    private fun askPassword(): String {
        while (true) {
            val password = input.password(text.password(MIN_PASSWORD))
            if (password.isNullOrEmpty()) stop(text.cancelled)
            val problem = problemWith(password) ?: return password
            if (!input.interactive) stop("$problem ${text.nothingWritten}")
            say("$problem ${text.tryAgain}\n")
        }
    }

    private fun problemWith(password: String): String? = when {
        // 일부 Windows 터미널은 한글을 깨진 글자로 넘긴다. 그대로 쓰면 다시 열 수 없는 묶음이 된다
        password.any { it.isISOControl() || it == '\uFFFD' } -> text.passwordUnreadable
        password.length < MIN_PASSWORD -> text.passwordTooShort(MIN_PASSWORD)
        input.interactive && input.password(text.passwordAgain) != password -> text.passwordMismatch
        else -> null
    }
}

private const val MIN_PASSWORD = 12

/** [3] 겹치지 않는 묶음 이름 */
internal fun bundlePath(folder: Path, now: LocalDateTime = LocalDateTime.now()): Path {
    val name = "devhaul-" + now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm"))
    return generateSequence(1) { it + 1 }
        .map { folder.resolve(if (it == 1) "$name.haul" else "$name-$it.haul") }
        .first { !it.exists() && !it.resolveSibling("${it.fileName}.part").exists() }
}

/** [4] 사람이 읽는 크기 */
internal fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    var size = bytes / 1024.0
    val unit = listOf("KB", "MB", "GB").firstOrNull { (size < 1024).also { small -> if (!small) size /= 1024 } } ?: "TB"
    return "%.1f %s".format(Locale.ROOT, size, unit)
}
