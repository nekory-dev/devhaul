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
import dev.devhaul.core.ai.AI_MODEL
import dev.devhaul.core.ai.FailureReader
import dev.devhaul.core.ai.Ollama
import dev.devhaul.core.ai.ReaderState
import dev.devhaul.core.check.findProjects
import dev.devhaul.core.verify.CauseKind
import dev.devhaul.core.verify.Step
import dev.devhaul.core.verify.StepResult
import dev.devhaul.core.verify.StepState
import dev.devhaul.core.verify.VerifyTarget
import dev.devhaul.core.verify.buildCommands
import dev.devhaul.core.verify.findTargets
import dev.devhaul.core.verify.verify
import java.io.IOException
import java.nio.charset.Charset
import java.nio.file.Path

/** 옮긴 프로젝트가 돌아가는지 확인한다. 하나라도 실패하면 1 로 끝낸다. */
class Verify(
    messages: Messages,
    private val input: UserInput = ConsoleInput,
    private val charset: Charset = System.out.charset(),
    private val reader: FailureReader = Ollama(),
    private val check: (VerifyTarget, Boolean, (Step) -> Unit) -> List<StepResult> = { target, start, onStep -> verify(target, start, onStep = onStep) },
) : CliktCommand(name = "verify") {
    private val text = messages.verify
    private val layout by lazy { Layout(charset, terminal.windowWidth()) }

    /** 실패하면 로컬 AI 에게 설명을 들을지. 답하지 않으면 더 묻지 않음 */
    private var explaining = false
    private var unexplained = false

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

        // 빌드하는 동안 자리를 비울 수 있으므로 AI 를 쓸지도 미리 묻는다
        val ai = if (yes) ReaderState.ABSENT else reader.state()
        explaining = ai == ReaderState.READY && agreed(text.confirmAi)

        val passed = targets.count { target ->
            echo("\n${bold(displayName(root, target.folder))}")
            val results = check(target, startApps) { echo("    ${gray(text.running(it))}") }
            results.forEach { show(it, target) }
            if (startApps && results.none { it.step == Step.START }) echo("    ${gray(text.noApp)}")
            unexplained = unexplained || results.any { it.message.isNotEmpty() && it.causes.isEmpty() }
            results.all { it.state == StepState.PASSED }
        }
        if (ai == ReaderState.NO_MODEL && unexplained) echo("\n${layout.hint(text.aiModelMissing(AI_MODEL))}")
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

    /** [2] 빌드 도구가 남긴 말 그대로와, 허락했으면 그 아래에 AI 의 설명 */
    private fun showMessage(result: StepResult, target: VerifyTarget) {
        if (result.message.isEmpty()) return
        val width = terminal.windowWidth()?.minus(8)
        fun quote(line: String) = foldWords(printable(line), width).forEach { echo("        $it") }
        echo(layout.detail(text.said(result.step, target.tool)))
        result.message.forEach(::quote)
        // 규칙이 까닭을 알면 그쪽이 더 확실하다
        if (!explaining || result.causes.any { it.kind != CauseKind.ENV_FILE }) return
        val explanation = try {
            ProgressLine(terminal, enabled = true, charset).use {
                it.show(text.aiReading)
                reader.explain(result.message, text.language)
            }
        } catch (e: IOException) {
            explaining = false
            echo(layout.detail(text.aiStopped))
            return
        }
        echo(layout.detail(text.aiSaid))
        quote(explanation)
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
