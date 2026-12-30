package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import dev.devhaul.core.check.findProjects
import dev.devhaul.core.tools.ToolCheck
import dev.devhaul.core.tools.ToolState
import dev.devhaul.core.tools.checkTools
import java.nio.file.Path

/**
 * 프로젝트에 필요한 도구를 보여 주고, `--install` 이 있으면 없는 것을 설치한다.
 * - 조사만 할 때는 없는 도구가 있어도 0 으로 끝낸다. 설치할 때는 없는 도구가 남으면 1
 */
class Tools(
    messages: Messages,
    private val input: UserInput = ConsoleInput,
    private val system: ToolSystem = ToolSystem(),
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
        val root = directory.toRealPath()
        val projects = findProjects(root)
        if (projects.isEmpty()) {
            echo(text.noProjects)
            throw ProgramResult(1)
        }
        val checks = checkTools(projects, system.inspect())
        echo(renderTools(text, root, checks))
        if (install) {
            if (!ToolInstaller(text, system, input) { echo(it) }.install(root, projects, yes)) throw ProgramResult(1)
        } else {
            if (checks.any { it.state == ToolState.MISSING }) echo(text.installHint)
            echo(text.limits)
        }
    }
}

/** [1] 필요한 도구와 그 도구를 쓰는 프로젝트. unpack 도 복원한 뒤에 보여 준다 */
internal fun renderTools(text: ToolMessages, root: Path, checks: List<ToolCheck>): String = buildString {
    if (checks.isEmpty()) {
        appendLine(text.noRequirements)
        return@buildString
    }
    appendLine(text.title)
    checks.forEach { check ->
        appendLine("[${text.label(check.state)}] ${text.describe(check.tool, check.version)}")
        wrap(check.projects.map { displayName(root, it) }).forEach { appendLine("    $it") }
    }
}
