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
import dev.devhaul.core.check.DockerCheckup
import dev.devhaul.core.check.Problem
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

    private val json by option("--json", help = text.jsonHelp).flag()
    private val redact by option("--redact", help = text.redactHelp).flag()

    override fun help(context: Context) = text.checkHelp

    override fun run() {
        val root = directory.toRealPath()
        val inspection = CompletableFuture.supplyAsync(inspectDocker)
        val checkup = checkUp(root)
        val found = Report(root, checkup, inspection.join())
        val report = if (redact) Redactor().redact(found) else found
        echo(if (json) renderJson(report, devhaulVersion()) else render(report))
        if (report.nothingFound || !report.complete) throw ProgramResult(1)
    }

    private class Row(val name: String, val problem: Problem) {
        val severity get() = problem.kind.severity
    }

    /** [1] 파일과 Docker 의 진단 결과를 한 목록으로 */
    private fun rows(report: Report): List<Row> =
        report.checkup.findings.map { Row(displayName(report.root, it.path), it.problem) } +
            report.docker.findings.map { Row(it.name ?: "Docker", it.problem) }

    /** [2] 사람이 읽는 결과. 아직 조사하지 않는 것도 알려 안전하다고 오해하지 않게 한다 */
    private fun render(report: Report): String = buildString {
        val rows = rows(report)
        val (failed, losses) = rows.partition { it.severity == Severity.UNKNOWN }
        val repositories = report.checkup.repositories.size
        appendLine(
            when {
                report.nothingFound -> text.nothingFound
                losses.isEmpty() -> text.noLosses(repositories)
                else -> text.losses(losses.size, repositories)
            },
        )
        if (failed.isNotEmpty()) appendLine(text.failures(failed.size))

        if (rows.isNotEmpty()) {
            appendLine()
            append(renderRows(rows))
        }
        appendLine()
        if (!report.docker.installed) appendLine(text.dockerNotFound)
        append(text.limits.joinToString("\n"))
    }

    /**
     * [3] 결과 목록. 심각한 것부터 보여 준다
     * - 같은 문제가 여러 곳에 있으면 문장은 한 번만 쓰고 이름을 모음. 하나뿐인 문제가 묻히지 않게 그 뒤에 둠
     * - 줄여 쓴 문장은 내용이 달라도 같을 수 있어, 문장이 아니라 문제를 비교함
     */
    private fun renderRows(rows: List<Row>): String = buildString {
        val (repeated, single) = rows.groupBy { it.problem }.values.partition { it.size >= MIN_GROUP }
        val singles = single.flatten().toSet()
        val labelWidth = rows.maxOf { text.label(it.severity).length } + 2
        val nameWidth = singles.maxOfOrNull { it.name.length } ?: 0
        for (severity in Severity.entries) {
            val label = "[${text.label(severity)}]".padEnd(labelWidth)
            rows.filter { it.severity == severity && it in singles }
                .forEach { appendLine("$label ${it.name.padEnd(nameWidth)}  ${text.describe(it.problem)}") }
            repeated.filter { it.first().severity == severity }.forEach { group ->
                appendLine("$label ${text.describe(group.first().problem)} (${text.places(group.size)})")
                wrap(group.map { it.name }).forEach { appendLine("    $it") }
            }
        }
    }
}

/** 이보다 적으면 묶어도 줄이 줄지 않는다 */
private const val MIN_GROUP = 3

private const val LINE_WIDTH = 90

/** [4] 이름을 쉼표로 이어 쓰고 길면 줄을 바꾼다. 이름 중간에서는 바꾸지 않는다 */
internal fun wrap(names: List<String>, width: Int = LINE_WIDTH): List<String> =
    names.fold(emptyList()) { lines, name ->
        val last = lines.lastOrNull()
        when {
            last == null -> listOf(name)
            last.length + name.length + 2 > width -> lines.dropLast(1) + "$last," + name
            else -> lines.dropLast(1) + "$last, $name"
        }
    }

/** [5] 조사한 폴더 기준의 이름. 파일 이름의 제어 문자는 터미널을 조작할 수 있어 바꾼다 */
internal fun displayName(root: Path, path: Path): String {
    val name = if (path == root) root.name.ifEmpty { root.pathString } else path.relativeTo(root).pathString
    return printable(name)
}

internal fun printable(name: String) = name.replace(Regex("""\p{Cntrl}"""), "?")
