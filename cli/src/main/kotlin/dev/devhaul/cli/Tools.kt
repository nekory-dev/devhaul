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
import dev.devhaul.core.check.findProjects
import dev.devhaul.core.tools.ToolCheck
import dev.devhaul.core.tools.ToolState
import dev.devhaul.core.tools.checkTools
import java.nio.charset.Charset
import java.nio.file.Path

/**
 * 프로젝트에 필요한 도구를 보여 주고, `--install` 이 있으면 없는 것을 설치한다.
 * - 조사만 할 때는 없는 도구가 있어도 0 으로 끝낸다. 설치할 때는 없는 도구가 남으면 1
 */
class Tools(
    messages: Messages,
    private val input: UserInput = ConsoleInput,
    private val system: ToolSystem = ToolSystem(),
    private val charset: Charset = System.out.charset(),
) : CliktCommand(name = "tools") {
    private val text = messages.tools

    private val directory by argument("folder")
        .path(mustExist = true, canBeFile = false)
        .help(text.folderHelp)
        .default(Path.of(""))
    private val install by option("--install", help = text.installHelp).flag()
    private val yes by option("--yes", help = text.yesHelp).flag()

    override fun help(context: Context) = text.help

    override fun run() {
        val layout = Layout(charset, terminal.windowWidth())
        val root = directory.toRealPath()
        val projects = findProjects(root)
        if (projects.isEmpty()) {
            echo(text.noProjects)
            throw ProgramResult(1)
        }
        val checks = checkTools(projects, system.inspect())
        echo(renderTools(text, layout, root, checks))
        if (install) {
            if (!ToolInstaller(text, layout, system, input) { echo(it) }.install(root, projects, yes)) throw ProgramResult(1)
        } else {
            if (checks.any { it.state == ToolState.MISSING }) echo("${layout.paragraph(text.installHint)}\n")
            echo(layout.hint(text.limits))
        }
    }
}

/** [1] 필요한 도구와 그 도구를 쓰는 프로젝트. unpack 도 복원한 뒤에 보여 준다 */
internal fun renderTools(text: ToolMessages, layout: Layout, root: Path, checks: List<ToolCheck>): String {
    if (checks.isEmpty()) return layout.paragraph(text.noRequirements) + "\n"
    val items = checks.map { check ->
        val mark = when (check.state) {
            ToolState.MISSING -> layout.bad
            ToolState.AUTOMATIC -> layout.minor
            ToolState.INSTALLED -> layout.good
        }
        "  $mark ${text.describe(check.tool, check.version)}  ${gray(text.label(check.state))}" + layout.under(check.projects.map { displayName(root, it) })
    }
    return layout.section(text.title, items) + "\n"
}
