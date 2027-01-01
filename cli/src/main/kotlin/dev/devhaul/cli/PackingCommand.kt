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
import dev.devhaul.core.pack.ProjectStatus
import dev.devhaul.core.pack.SourceChangedException
import dev.devhaul.core.pack.Whereabouts
import dev.devhaul.core.pack.advise
import dev.devhaul.core.pack.packBundle
import dev.devhaul.core.pack.planPack
import java.io.IOException
import java.nio.charset.Charset
import java.nio.file.Path

/**
 * 묶기로 고른 것.
 *
 * @property picked 목록에서 직접 골랐는지
 * @property all 고르기 전의 계획
 */
class Selection(val root: Path, val plan: PackPlan, val secrets: Set<Path>, val picked: Boolean = false, val all: PackPlan = plan) {
    /** 묶으려던 것 중 묶을 수 없는 것이 있는지 */
    val lost get() = plan.notes.any { it.kind.lost }
    val bytes get() = plan.files.sumOf { it.size } + plan.secrets.filter { it.path in secrets }.sumOf { it.size }
}

/**
 * 프로젝트를 골라 묶는 명령의 공통 부분. `pack` 과 `send` 가 함께 쓴다.
 * - 비밀 파일은 사용자가 고른 것만 묶는다
 * - 두고 갈 프로젝트가 있으면 사용자가 승인해야 넘어간다
 */
abstract class PackingCommand(
    name: String,
    messages: Messages,
    protected val input: UserInput,
    private val charset: Charset = System.out.charset(),
) : CliktCommand(name = name) {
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
        val plan = looking { planPack(root) }
        if (plan.projects.isEmpty()) {
            echo(text.nothingToPack)
            throw ProgramResult(1)
        }
        val secrets = selectSecrets(root, plan)
        val choosable = plan.projects.size + plan.secrets.size > 1 || plan.takeable.isNotEmpty()
        if (pick && !yes && choosable && input.canPick(terminal)) return choose(root, plan, secrets)
        return Selection(root, plan, secrets).also { show(it, emptyList()) }
    }

    /**
     * 추천을 보여 주고, 목록에서 바꾸게 하고, 두고 갈 것을 승인받음
     * - 추천대로 해도 모두 가져가면 추천 화면을 건너뜀
     * - 승인하지 않으면 고른 것을 그대로 두고 목록으로 돌아감
     */
    private fun choose(root: Path, plan: PackPlan, secrets: Set<Path>): Selection {
        val (advice, all) = looking { advise(plan) to plan.withExtras() }
        val named = plan.projects.filter { project -> secrets.any { it.startsWith(project) } }.toSet()
        val menu = AmountMenu(root, plan, advice, named, text, charset)
        val taking = if (menu.trivial) plan.projects.toSet() else input.pick(Headed(menu, typed(directory)), terminal) ?: stop(text.cancelled)
        val list = PickList(root, all, secrets, text, charset, taking, advice)
        while (true) {
            val picked = input.pick(Headed(list, typed(directory)), terminal) ?: stop(text.cancelled)
            val selection = Selection(root, all.only(picked.projects), picked.secrets, picked = true, all)
            val leaving = advice.projects.filter { it.path !in picked.projects }
            show(selection, leaving)
            if (leaving.isEmpty() || approve(leaving)) return selection
        }
    }

    /** 프로젝트가 많으면 오래 걸리므로 살펴보는 중임을 보여 줌 */
    private fun <T> looking(work: () -> T): T = ProgressLine(terminal, enabled = true, charset).use {
        it.show(text.checkingProjects)
        work()
    }

    private fun show(selection: Selection, leaving: List<ProjectStatus>) =
        echo(PackScreen(text, selection, leaving, charset, terminal.windowWidth()).render())

    /** 두고 갈 것 승인받기. 잃는 것이 있으면 그냥 Enter 를 누르는 것은 승인이 아님 */
    private fun approve(leaving: List<ProjectStatus>): Boolean {
        val lost = leaving.count { it.place != Whereabouts.ON_REMOTE }
        val question = if (lost > 0) text.approveLoss(lost) else text.approveLeaving(leaving.size)
        val answer = input.line(foldWords(question, terminal.windowWidth()).joinToString("\n") + " ") ?: stop(text.cancelled)
        return answer.trim().lowercase().let { it in setOf("y", "yes") || it.isEmpty() && lost == 0 }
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

    /** [5] 문장을 창의 너비에 맞춰 단어 사이에서 줄을 바꿔 보여 줌 */
    protected fun say(message: String) = echo(foldWords(message, terminal.windowWidth()).joinToString("\n"))
}
