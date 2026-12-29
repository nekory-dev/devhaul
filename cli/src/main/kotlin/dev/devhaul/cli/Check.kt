package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.types.path
import dev.devhaul.core.check.Checkup
import dev.devhaul.core.check.DockerCheckup
import dev.devhaul.core.check.Severity
import dev.devhaul.core.check.checkDocker
import dev.devhaul.core.check.checkUp
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.relativeTo

/** 반납 진단. 잃는 것이 있어도 진단에 성공했으면 0, 조사하지 못한 곳이 있으면 1 로 끝낸다. */
class Check(
    private val text: Messages,
    private val inspectDocker: () -> DockerCheckup = ::checkDocker,
) : CliktCommand(name = "check") {
    private val directory by argument("folder")
        .path(mustExist = true, canBeFile = false)
        .help(text.folderHelp)
        .default(Path.of(""))

    override fun help(context: Context) = text.checkHelp

    override fun run() {
        val root = directory.toRealPath()
        val inspection = CompletableFuture.supplyAsync(inspectDocker)
        val checkup = checkUp(root)
        val docker = inspection.join()
        val rows = rows(root, checkup, docker)
        echo(render(checkup, rows, docker.installed))
        if (nothingFound(checkup) || rows.any { it.severity == Severity.UNKNOWN }) throw ProgramResult(1)
    }

    private class Row(val severity: Severity, val name: String, val message: String)

    /** [1] 파일과 Docker 의 진단 결과를 한 목록으로 */
    private fun rows(root: Path, checkup: Checkup, docker: DockerCheckup): List<Row> =
        checkup.findings.map { Row(it.kind.severity, displayName(root, it.path), text.describe(it.problem)) } +
            docker.findings.map { Row(it.kind.severity, it.name, text.describe(it.problem)) }

    /** [2] 사람이 읽는 결과. 아직 조사하지 않는 것도 알려 안전하다고 오해하지 않게 한다 */
    private fun render(checkup: Checkup, rows: List<Row>, dockerInstalled: Boolean): String = buildString {
        val (failed, losses) = rows.partition { it.severity == Severity.UNKNOWN }
        val repositories = checkup.repositories.size
        appendLine(
            when {
                nothingFound(checkup) -> text.nothingFound
                losses.isEmpty() -> text.noLosses(repositories)
                else -> text.losses(losses.size, repositories)
            },
        )
        if (failed.isNotEmpty()) appendLine(text.failures(failed.size))

        if (rows.isNotEmpty()) {
            appendLine()
            val labelWidth = rows.maxOf { text.label(it.severity).length } + 2
            val nameWidth = rows.maxOf { it.name.length }
            (losses.sortedBy { it.severity } + failed).forEach {
                val label = "[${text.label(it.severity)}]".padEnd(labelWidth)
                appendLine("$label ${it.name.padEnd(nameWidth)}  ${it.message}")
            }
        }
        appendLine()
        if (!dockerInstalled) appendLine(text.dockerNotFound)
        append(text.limits.joinToString("\n"))
    }

    private fun nothingFound(checkup: Checkup) = checkup.repositories.isEmpty() && checkup.projects.isEmpty()
}

/** [3] 조사한 폴더 기준의 이름. 파일 이름의 제어 문자는 터미널을 조작할 수 있어 바꾼다 */
private fun displayName(root: Path, path: Path): String {
    val name = if (path == root) root.name.ifEmpty { root.pathString } else path.relativeTo(root).pathString
    return name.replace(Regex("""\p{Cntrl}"""), "?")
}
