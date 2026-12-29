package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import dev.devhaul.core.pack.DamagedBundleException
import dev.devhaul.core.pack.DestinationInsideException
import dev.devhaul.core.pack.NoteKind
import dev.devhaul.core.pack.PackPlan
import dev.devhaul.core.pack.PackResult
import dev.devhaul.core.pack.SecretFile
import dev.devhaul.core.pack.SourceChangedException
import dev.devhaul.core.pack.packBundle
import dev.devhaul.core.pack.planPack
import java.io.IOException
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.io.path.pathString

/**
 * 프로젝트를 암호화한 묶음으로 만든다.
 * - `--to` 가 없으면 미리보기만 한다
 * - 비밀 파일은 사용자가 고른 것만 묶는다
 * - 묶으려던 것을 하나라도 못 묶었으면 1 로 끝낸다
 */
class Pack(messages: Messages, private val input: UserInput = ConsoleInput) : CliktCommand(name = "pack") {
    private val text = messages.pack

    private val directory by argument("folder")
        .path(mustExist = true, canBeFile = false)
        .help(text.folderHelp)
        .default(Path.of(""))
    private val to by option("--to", help = text.toHelp).path(mustExist = true, canBeFile = false)
    private val withSecrets by option("--with-secrets", help = text.withSecretsHelp).flag()
    private val secret by option("--secret", help = text.secretHelp).multiple()
    private val yes by option("--yes", help = text.yesHelp).flag()

    override fun help(context: Context) = text.help

    override fun run() {
        val root = directory.toRealPath()
        val plan = planPack(root)
        if (plan.projects.isEmpty()) {
            echo(text.nothingToPack)
            throw ProgramResult(1)
        }
        val secrets = selectSecrets(root, plan)
        echo(render(root, plan, secrets))

        val lost = plan.notes.any { it.kind.lost }
        val folder = to
        if (folder == null) {
            echo(text.preview)
            if (lost) throw ProgramResult(1)
            return
        }
        if (withSecrets && secrets.isNotEmpty() && !yes) confirm(secrets.size)
        val result = pack(root, plan, secrets, folder, askPassword())
        if (result.unreadable.isNotEmpty()) {
            echo("${text.note(NoteKind.UNREADABLE)}:")
            result.unreadable.forEach { echo("    ${displayName(root, it)}") }
        }
        echo(text.done(result.bundle.pathString, result.files, formatSize(result.bundleSize)))
        echo(text.keepPassword)
        if (lost || result.unreadable.isNotEmpty()) throw ProgramResult(1)
    }

    /**
     * [1] 묶을 비밀 파일
     * - 키는 `--secret` 에 파일을 직접 적었을 때만 고름
     * - 맞는 파일이 없는 `--secret` 은 잘못 적은 것이므로 멈춤
     */
    private fun selectSecrets(root: Path, plan: PackPlan): Set<Path> {
        val named = secret.flatMap { name ->
            val path = root.resolve(name).normalize()
            plan.secrets.filter { it.path == path || it.bulk && it.path.startsWith(path) }
                .ifEmpty { stop(text.unknownSecret(name)) }
        }
        val all = if (withSecrets) plan.secrets.filter { it.bulk } else emptyList()
        return (named + all).map { it.path }.toSet()
    }

    private fun confirm(count: Int) {
        if (!input.interactive) stop(text.confirmNeeded)
        if (input.line(text.confirmSecrets(count))?.trim()?.lowercase() !in setOf("y", "yes")) stop(text.cancelled)
    }

    /** [2] 비밀번호 받기. 터미널이 아니면 표준 입력의 첫 줄. 명령줄 인자는 다른 프로그램이 볼 수 있어 쓰지 않음 */
    private fun askPassword(): String {
        val password = input.password(text.password) ?: stop(text.cancelled)
        // 일부 Windows 터미널은 한글을 깨진 글자로 넘긴다. 그대로 쓰면 다시 열 수 없는 묶음이 된다
        if (password.any { it.isISOControl() || it == '\uFFFD' }) stop(text.passwordUnreadable)
        if (password.length < MIN_PASSWORD) stop(text.passwordTooShort(MIN_PASSWORD))
        if (input.interactive && input.password(text.passwordAgain) != password) stop(text.passwordMismatch)
        return password
    }

    private fun pack(root: Path, plan: PackPlan, secrets: Set<Path>, folder: Path, password: String): PackResult = try {
        packBundle(
            plan, secrets, bundlePath(folder), password,
            onProject = { echo(text.packing(displayName(root, it)), err = true) },
            onVerify = { echo(text.verifying, err = true) },
        )
    } catch (e: SourceChangedException) {
        stop(text.changed(displayName(root, e.path)))
    } catch (e: DestinationInsideException) {
        stop(text.destinationInside(displayName(root, e.project)))
    } catch (e: DamagedBundleException) {
        stop(text.verifyFailed)
    } catch (e: IOException) {
        stop(text.failed(e.message ?: e.javaClass.simpleName))
    }

    private fun stop(message: String): Nothing {
        echo(message, err = true)
        throw ProgramResult(1)
    }

    /** [3] 묶을 것과 뺄 것. 뺀 것은 이유와 함께 보여 준다 */
    private fun render(root: Path, plan: PackPlan, selected: Set<Path>): String = buildString {
        val (packed, left) = plan.secrets.partition { it.path in selected }
        val size = plan.files.sumOf { it.size } + packed.sumOf { it.size }
        appendLine(text.summary(plan.projects.size, plan.files.size + packed.size, formatSize(size)))
        appendNames(plan.projects.map { displayName(root, it) })

        plan.notes.groupBy { it.kind }.toSortedMap(compareByDescending<NoteKind> { it.lost }.thenBy { it }).forEach { (kind, notes) ->
            appendLine().appendLine("${text.note(kind)} (${notes.size})")
            when {
                // 개수가 많고 이름이 되풀이되므로 폴더 이름만 센다. 전체 목록은 묶음에 적는다
                kind == NoteKind.REGENERATED -> appendNames(countByName(notes.map { it.path }), MAX_NAMES)
                kind.lost -> appendNames(notes.map { displayName(root, it.path) })
                else -> appendNames(notes.map { displayName(root, it.path) }, MAX_NAMES)
            }
        }
        if (plan.outside.isNotEmpty()) {
            appendLine().appendLine("${text.outside} (${plan.outside.size})")
            val (system, others) = plan.outside.partition { isMacMetadata(it) }
            appendNames(others.map { displayName(root, it) } + countByName(system), MAX_OUTSIDE)
        }
        appendSecrets(root, text.selectedSecrets, packed)
        appendSecrets(root, text.leftSecrets, left)
        if (left.isNotEmpty()) appendLine(text.secretHint)
        appendLine().appendLine(text.limits)
    }

    private fun StringBuilder.appendNames(names: List<String>, limit: Int = Int.MAX_VALUE) {
        val shown = names.take(limit) + if (names.size > limit) listOf(text.more(names.size - limit)) else emptyList()
        wrap(shown).forEach { appendLine("    $it") }
    }

    private fun StringBuilder.appendSecrets(root: Path, title: String, secrets: List<SecretFile>) {
        if (secrets.isEmpty()) return
        appendLine().appendLine("$title (${secrets.size})")
        val width = secrets.maxOf { displayName(root, it.path).length }
        secrets.forEach {
            val key = if (it.bulk) "" else "  (${text.keyOnly})"
            appendLine("    ${displayName(root, it.path).padEnd(width)}  ${formatSize(it.size)}$key")
        }
    }
}

private const val MIN_PASSWORD = 12
private const val MAX_NAMES = 10
private const val MAX_OUTSIDE = 30

/** macOS 가 다른 디스크에 복사할 때 파일마다 만드는 부속 파일 */
private fun isMacMetadata(path: Path) = path.name.startsWith("._")

/** [4] 이름마다 개수. 많은 것부터 */
private fun countByName(paths: List<Path>): List<String> =
    paths.groupingBy { if (isMacMetadata(it)) "._*" else displayName(it.parent, it) }.eachCount().entries
        .sortedByDescending { it.value }.map { (name, count) -> if (count == 1) name else "$name ($count)" }

/** [5] 겹치지 않는 묶음 이름 */
internal fun bundlePath(folder: Path, now: LocalDateTime = LocalDateTime.now()): Path {
    val name = "devhaul-" + now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm"))
    return generateSequence(1) { it + 1 }
        .map { folder.resolve(if (it == 1) "$name.haul" else "$name-$it.haul") }
        .first { !it.exists() && !it.resolveSibling("${it.fileName}.part").exists() }
}

/** [6] 사람이 읽는 크기 */
internal fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    var size = bytes / 1024.0
    val unit = listOf("KB", "MB", "GB").firstOrNull { (size < 1024).also { small -> if (!small) size /= 1024 } } ?: "TB"
    return "%.1f %s".format(Locale.ROOT, size, unit)
}
