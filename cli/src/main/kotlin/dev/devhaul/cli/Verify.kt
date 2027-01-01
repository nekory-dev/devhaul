package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.terminal
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextStyles.bold
import dev.devhaul.core.check.findProjects
import dev.devhaul.core.verify.Step
import dev.devhaul.core.verify.StepResult
import dev.devhaul.core.verify.StepState
import dev.devhaul.core.verify.VerifyTarget
import dev.devhaul.core.verify.buildCommands
import dev.devhaul.core.verify.findTargets
import dev.devhaul.core.verify.verify
import java.nio.charset.Charset
import java.nio.file.Path

/** 옮긴 프로젝트가 돌아가는지 확인한다. 하나라도 실패하면 1 로 끝낸다. */
class Verify(
    messages: Messages,
    private val input: UserInput = ConsoleInput,
    charset: Charset = System.out.charset(),
    private val check: (VerifyTarget, Boolean, (Step) -> Unit) -> List<StepResult> = { target, start, onStep -> verify(target, start, onStep = onStep) },
) : CliktCommand(name = "verify") {
    private val text = messages.verify
    private val layout by lazy { Layout(charset, terminal.windowWidth()) }

    private val directory by argument("folder")
        .path(mustExist = true, canBeFile = false)
        .help(text.folderHelp)
        .default(Path.of(""))
    private val yes by option("--yes", help = text.yesHelp).flag()
    private val start by option("--start", help = text.startHelp).flag()

    override fun help(context: Context) = text.help

    override fun run() {
        val root = directory.toRealPath()
        val found = findProjects(root).ifEmpty { listOf(root) }.associateWith(::findTargets)
        val targets = found.values.flatten()
        found.filterValues { it.isEmpty() }.keys.takeIf { it.isNotEmpty() && targets.isNotEmpty() }?.let { projects ->
            echo("${layout.group(layout.minor, text.skipped, projects.map { displayName(root, it) })}\n")
        }
        if (targets.isEmpty()) stop(text.nothing)

        echo(layout.title(text.willRun))
        targets.forEach { target ->
            echo("  ${displayName(root, target.folder)}")
            // 그대로 복사할 수 있게 명령은 줄을 바꾸지 않는다
            buildCommands(target).forEach { (_, command) -> echo("      ${gray(short(command, target))}") }
        }
        echo()
        if (!yes) {
            if (!input.interactive) stop(text.confirmNeeded)
            if (!agreed(text.confirm)) stop(text.cancelled)
        }
        val startApps = start || !yes && agreed(text.confirmStart)

        val passed = targets.count { target ->
            echo("\n${bold(displayName(root, target.folder))}")
            val results = check(target, startApps) { echo("    ${gray(text.running(it))}") }
            results.forEach { show(it, target) }
            if (startApps && results.none { it.step == Step.START }) echo("    ${gray(text.noApp)}")
            results.all { it.state == StepState.PASSED }
        }
        echo("\n${layout.title(text.summary(passed, targets.size))}")
        if (passed < targets.size) throw ProgramResult(1)
    }

    private fun agreed(question: String) = input.line(layout.paragraph(question))?.trim()?.lowercase() in setOf("y", "yes")

    /** [1] 결과 한 줄과, 실패했으면 까닭과 남긴 말과 직접 해 볼 명령. 전체 출력에는 비밀 값이 섞일 수 있어 보여 주지 않는다 */
    private fun show(result: StepResult, target: VerifyTarget) {
        val mark = when (result.state) {
            StepState.PASSED -> layout.good
            StepState.FAILED, StepState.TIMED_OUT -> layout.bad
            StepState.SKIPPED -> layout.minor
        }
        echo("  $mark ${text.step(result.step)}  ${gray(text.label(result.state))}")
        if (result.state != StepState.FAILED && result.state != StepState.TIMED_OUT) return
        val causes = result.causes.map(text::cause)
        causes.ifEmpty { if (result.message.isEmpty()) listOf(text.unknownCause) else emptyList() }.forEach { echo(foldWords(it, terminal.windowWidth()?.minus(6)).joinToString("\n") { line -> "      $line" }) }
        showMessage(result, target)
        echo(layout.detail(text.runYourself))
        echo("        ${short(result.command, target)}")
    }

    /** [2] 빌드 도구가 남긴 말 그대로 */
    private fun showMessage(result: StepResult, target: VerifyTarget) {
        if (result.message.isEmpty()) return
        val width = terminal.windowWidth()?.minus(8)
        echo(layout.detail(text.said(result.step, target.tool)))
        result.message.flatMap { foldWords(printable(it), width) }.forEach { echo("        $it") }
    }

    /** 프로젝트 폴더에서 그대로 실행할 수 있는 짧은 명령 */
    private fun short(command: List<String>, target: VerifyTarget) = command.joinToString(" ") { part ->
        val path = try {
            Path.of(part)
        } catch (e: java.nio.file.InvalidPathException) {
            null
        }
        val name = if (path != null && path.isAbsolute && path.startsWith(target.folder)) {
            target.folder.relativize(path).let { if (it.nameCount == 1) Path.of(".").resolve(it) else it }.toString()
        } else {
            part
        }
        printable(if (' ' in name) "\"$name\"" else name)
    }

    private fun stop(message: String): Nothing {
        echo(message, err = true)
        throw ProgramResult(1)
    }
}
