package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.terminal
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
import kotlin.io.path.name

/** 묶기로 고른 것. [picked] 는 목록에서 직접 골랐는지 */
class Selection(val root: Path, val plan: PackPlan, val secrets: Set<Path>, val picked: Boolean = false) {
    /** 묶으려던 것 중 묶을 수 없는 것이 있는지 */
    val lost get() = plan.notes.any { it.kind.lost }
    val bytes get() = plan.files.sumOf { it.size } + plan.secrets.filter { it.path in secrets }.sumOf { it.size }
}

/**
 * 프로젝트를 골라 묶는 명령의 공통 부분. `pack` 과 `send` 가 함께 쓴다.
 * - 비밀 파일은 사용자가 고른 것만 묶는다
 */
abstract class PackingCommand(name: String, messages: Messages, protected val input: UserInput) : CliktCommand(name = name) {
    protected val text = messages.pack

    private val directory by argument("folder")
        .path(mustExist = true, canBeFile = false)
        .help(text.folderHelp)
        .default(Path.of(""))
    private val withSecrets by option("--with-secrets", help = text.withSecretsHelp).flag()
    private val secret by option("--secret", help = text.secretHelp).multiple()
    private val yes by option("--yes", help = text.yesHelp).flag()

    /** [1] 묶을 것을 찾아 고르게 하고 보여 줌. 아무것도 쓰지 않음 */
    protected fun select(pick: Boolean): Selection {
        val root = directory.toRealPath()
        val plan = planPack(root)
        if (plan.projects.isEmpty()) {
            echo(text.nothingToPack)
            throw ProgramResult(1)
        }
        val secrets = selectSecrets(root, plan)
        val list = PickList(root, plan, secrets, text)
        val selection = if (!pick || yes || list.trivial || !input.canPick(terminal)) {
            Selection(root, plan, secrets)
        } else {
            val picked = input.pick(list, terminal) ?: stop(text.cancelled)
            Selection(root, plan.only(picked.projects), picked.secrets, picked = true)
        }
        echo(render(selection, leftOut = plan.projects - selection.plan.projects.toSet()))
        return selection
    }

    /** [2] 비밀 설정을 모두 묶기 전에 확인받음 */
    protected fun confirmSecrets(selection: Selection) {
        if (!withSecrets || selection.secrets.isEmpty() || yes || selection.picked) return
        if (!input.interactive) stop(text.confirmNeeded)
        if (input.line(text.confirmSecrets(selection.secrets.size))?.trim()?.lowercase() !in setOf("y", "yes")) stop(text.cancelled)
    }

    /** [3] 묶고 확인. 열 수 없어 빠진 파일을 알림 */
    protected fun pack(selection: Selection, bundle: Path, password: String): PackResult {
        val result = write(selection, bundle, password)
        if (result.unreadable.isNotEmpty()) {
            echo("${text.note(NoteKind.UNREADABLE)}:")
            result.unreadable.forEach { echo("    ${displayName(selection.root, it)}") }
        }
        return result
    }

    private fun write(selection: Selection, bundle: Path, password: String): PackResult = try {
        packBundle(
            selection.plan, selection.secrets, bundle, password,
            onProject = { echo(text.packing(displayName(selection.root, it)), err = true) },
            onVerify = { echo(text.verifying, err = true) },
        )
    } catch (e: SourceChangedException) {
        stop(text.changed(displayName(selection.root, e.path)))
    } catch (e: DestinationInsideException) {
        stop(text.destinationInside(displayName(selection.root, e.project)))
    } catch (e: DamagedBundleException) {
        stop(text.verifyFailed)
    } catch (e: IOException) {
        stop(text.failed(e.message ?: e.javaClass.simpleName))
    }

    protected fun stop(message: String): Nothing {
        echo(message, err = true)
        throw ProgramResult(1)
    }

    /**
     * [4] 묶을 비밀 파일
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

    /** [5] 묶을 것과 뺄 것. 뺀 것은 이유와 함께 보여 준다 */
    private fun render(selection: Selection, leftOut: List<Path>): String = buildString {
        val (root, plan) = selection.root to selection.plan
        val (packed, left) = plan.secrets.partition { it.path in selection.secrets }
        val size = plan.files.sumOf { it.size } + packed.sumOf { it.size }
        appendLine(text.summary(plan.projects.size, plan.files.size + packed.size, formatSize(size)))
        appendNames(plan.projects.map { displayName(root, it) })

        if (leftOut.isNotEmpty()) {
            appendLine().appendLine("${text.leftOut} (${leftOut.size})")
            appendNames(leftOut.map { displayName(root, it) })
        }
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
        if (left.isNotEmpty() && !selection.picked) appendLine(text.secretHint)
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

private const val MAX_NAMES = 10
private const val MAX_OUTSIDE = 30

/** macOS 가 다른 디스크에 복사할 때 파일마다 만드는 부속 파일 */
private fun isMacMetadata(path: Path) = path.name.startsWith("._")

/** [6] 이름마다 개수. 많은 것부터 */
private fun countByName(paths: List<Path>): List<String> =
    paths.groupingBy { if (isMacMetadata(it)) "._*" else displayName(it.parent, it) }.eachCount().entries
        .sortedByDescending { it.value }.map { (name, count) -> if (count == 1) name else "$name ($count)" }
