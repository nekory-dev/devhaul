package dev.devhaul.cli

import dev.devhaul.core.tools.InstallFailedException
import dev.devhaul.core.tools.InstallPlan
import dev.devhaul.core.tools.InstalledTools
import dev.devhaul.core.tools.PackageManager
import dev.devhaul.core.tools.ToolState
import dev.devhaul.core.tools.checkTools
import dev.devhaul.core.tools.findInstalledTools
import dev.devhaul.core.tools.findPackageManager
import dev.devhaul.core.tools.install
import dev.devhaul.core.tools.planInstall
import java.nio.file.Path

/** 도구를 찾고 설치하는 방법. 시험에서는 가짜로 바꾼다 */
class ToolSystem(
    val inspect: () -> InstalledTools = ::findInstalledTools,
    val packageManager: () -> PackageManager? = ::findPackageManager,
    val run: ((List<String>) -> Int)? = null,
)

/**
 * 없는 도구를 확인받고 설치한다. `tools --install` 과 `unpack` 이 함께 쓴다.
 * - 실행할 명령을 먼저 보여 준다. 허락하지 않으면 아무것도 설치하지 않는다
 */
internal class ToolInstaller(
    private val text: ToolMessages,
    private val layout: Layout,
    private val system: ToolSystem,
    private val input: UserInput,
    private val echo: (String) -> Unit,
) {
    /** [1] 설치하고 다시 확인. 없는 도구가 남지 않았으면 true */
    fun install(root: Path, projects: List<Path>, yes: Boolean): Boolean {
        val installed = system.inspect()
        val checks = checkTools(projects, installed)
        if (checks.none { it.state == ToolState.MISSING }) return true
        val manager = system.packageManager() ?: return stop(text.noPackageManager)
        val plan = planInstall(checks, installed, manager)
        echo(render(plan))
        if (plan.commands.isEmpty()) return false
        if (!yes) {
            if (!input.interactive) return stop(text.confirmNeeded)
            if (input.line(text.confirm)?.trim()?.lowercase() !in setOf("y", "yes")) return stop(text.cancelled)
        }
        try {
            system.run?.let { install(plan, it) } ?: install(plan)
        } catch (e: InstallFailedException) {
            echo(text.failed(printCommand(e.command), e.exitCode))
        }
        // 설치 도구의 말을 믿지 않고 다시 찾아본다
        val after = checkTools(projects, system.inspect())
        echo(renderTools(text, layout, root, after))
        echo(layout.paragraph(text.newTerminal))
        return after.none { it.state == ToolState.MISSING }
    }

    private fun stop(message: String): Boolean {
        echo(layout.paragraph(message))
        return false
    }

    private fun render(plan: InstallPlan) = buildString {
        plan.problems.forEach { appendLine(layout.item(layout.caution, "${text.describe(it.tool, it.version)}: ${text.problem(it.kind)}")) }
        if (plan.commands.isNotEmpty()) {
            if (plan.problems.isNotEmpty()) appendLine()
            appendLine(layout.title(text.toInstall(plan.choices.joinToString { (tool, major) -> "${toolName(tool)} $major" })))
            // 그대로 복사할 수 있게 명령은 줄을 바꾸지 않는다
            plan.commands.forEach { appendLine("    ${printCommand(it)}") }
        }
    }.trimEnd() + "\n"
}

private fun printCommand(command: List<String>) = command.joinToString(" ") { if (' ' in it) "\"$it\"" else it }
