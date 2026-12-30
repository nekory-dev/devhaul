package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.types.path
import dev.devhaul.core.check.findProjects
import dev.devhaul.core.tools.InstalledTools
import dev.devhaul.core.tools.ToolCheck
import dev.devhaul.core.tools.checkTools
import dev.devhaul.core.tools.findInstalledTools
import java.nio.file.Path

/** 프로젝트에 필요한 도구를 보여 준다. 없는 도구가 있어도 조사에 성공했으면 0 으로 끝낸다. */
class Tools(messages: Messages, private val inspect: () -> InstalledTools = ::findInstalledTools) : CliktCommand(name = "tools") {
    private val text = messages.tools

    private val directory by argument("folder")
        .path(mustExist = true, canBeFile = false)
        .help(text.folderHelp)
        .default(Path.of(""))

    override fun help(context: Context) = text.help

    override fun run() {
        val root = directory.toRealPath()
        val projects = findProjects(root)
        if (projects.isEmpty()) {
            echo(text.noProjects)
            throw ProgramResult(1)
        }
        echo(renderTools(text, root, checkTools(projects, inspect())))
        echo(text.limits)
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
