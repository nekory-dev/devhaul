package dev.devhaul.cli

import com.github.ajalt.mordant.rendering.TextColors.brightRed
import com.github.ajalt.mordant.rendering.TextColors.brightYellow
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextStyles.bold
import dev.devhaul.core.check.DockerFinding
import dev.devhaul.core.check.Finding
import dev.devhaul.core.check.FindingKind
import dev.devhaul.core.check.Problem
import dev.devhaul.core.check.Severity
import java.nio.charset.Charset
import java.nio.file.Path

/**
 * 사람이 읽는 진단 결과. 문제의 종류가 아니라 프로젝트별로 모은다.
 * - 색은 터미널에서만 나온다. 색이 없어도 알아보게 심각한 정도마다 기호가 다르다
 * - 상자를 그리지 않는다. 한국어 Windows 의 터미널은 선을 두 칸으로 그려 어긋난다
 *
 * @param window 터미널의 너비. 터미널이 아니면 null 이고 줄을 바꾸지 않는다
 * @param all 줄이지 않고 모두 보여 줄지. 위험한 것은 이 값과 관계없이 줄이지 않는다
 */
internal class CheckScreen(
    private val text: Messages,
    private val report: Report,
    private val all: Boolean,
    charset: Charset,
    private val window: Int? = null,
) {
    private val marks = marksFor(charset)

    private class Line(val severity: Severity, val title: String, val detail: String)

    private class Section(val name: String, val lines: List<Line>) {
        val dangerous = lines.any { it.severity == Severity.DANGER }
    }

    private val findings = report.checkup.findings.filter { it.kind.severity != Severity.UNKNOWN }
    private val dockerFindings = report.docker.findings.filter { it.kind.severity != Severity.UNKNOWN }
    private val owners = (report.checkup.repositories + report.checkup.projects).sortedByDescending { it.nameCount }

    fun render(): String {
        val byOwner = findings.groupBy(::owner)
        // Git 에 없다는 것 말고 다른 문제가 없는 프로젝트는 이름만 모아 보여 준다
        val plain = byOwner.filterValues { it.size == 1 && it.single().problem == Problem.ProjectWithoutGit }.keys
            .takeIf { it.size > 1 }.orEmpty()
        val sections = (byOwner - plain).map { (owner, found) -> section(owner, found) }
        val docker = dockerFindings.takeIf { it.isNotEmpty() }?.let(::dockerSection)
        val (dangerous, cautious) = sections.partition { it.dangerous }
        val shown = if (all) cautious else cautious.take(MAX_CAUTIOUS)
        val width = (dangerous + shown + listOfNotNull(docker)).flatMap { it.lines }.maxOfOrNull { cellWidth(it.title) } ?: 0

        val blocks = buildList {
            add(header())
            dangerous.forEach { add(render(it, width)) }
            if (plain.isNotEmpty()) add(renderPlain(plain))
            shown.forEach { add(render(it, width)) }
            if (shown.size < cautious.size) add("${mark(Severity.CAUTION)} " + fold(text.moreCautions(cautious.size - shown.size), indent = 2).joinToString("\n  "))
            docker?.let { add(render(it, width)) }
            failures()?.let(::add)
            add(footer())
        }
        return blocks.joinToString("\n\n")
    }

    /** 둘러보는 화면의 한 줄들. 할 일이 있는 저장소를 먼저, Git 에 없기만 한 프로젝트를 나중에 둠 */
    fun rows(group: CheckGroup): List<CheckRow> = when (group) {
        CheckGroup.FAILED -> failed().map { (name, problem) -> CheckRow(name, listOf(text.title(problem))) }
        CheckGroup.DOCKER -> dockerFindings.sortedBy { it.kind.severity }.map { CheckRow(it.name?.let(::printable) ?: text.title(it.problem), listOf(text.title(it.problem))) }
        else -> sections(severityOf(group)).map { section -> CheckRow(section.name, section.lines.map { it.title }) }
    }

    /** 둘러보는 화면에서 여는 자세한 내용 */
    fun details(group: CheckGroup): List<String> {
        val sections = when (group) {
            CheckGroup.FAILED -> return failed().map { (name, problem) -> failure(name, problem) }.flatMap { it.lines() }
            CheckGroup.DOCKER -> listOf(dockerSection(dockerFindings))
            else -> sections(severityOf(group))
        }
        val width = sections.flatMap { it.lines }.maxOfOrNull { cellWidth(it.title) } ?: 0
        return sections.joinToString("\n\n") { render(it, width) }.lines()
    }

    private fun sections(severity: Severity) = findings.filter { it.kind.severity == severity }.groupBy(::owner)
        .map { (owner, found) -> section(owner, found) to found.all { it.problem == Problem.ProjectWithoutGit } }
        .sortedBy { it.second }.map { it.first }

    private fun severityOf(group: CheckGroup) = if (group == CheckGroup.DANGER) Severity.DANGER else Severity.CAUTION

    fun mark(group: CheckGroup) = when (group) {
        CheckGroup.DANGER -> mark(Severity.DANGER)
        CheckGroup.CAUTION, CheckGroup.DOCKER -> mark(Severity.CAUTION)
        CheckGroup.FAILED -> mark(Severity.UNKNOWN)
    }

    /** 둘러보는 화면을 닫은 뒤에 남길 요약 */
    fun summary(): String = listOf(header(), paragraph(text.seeAgain), footer()).joinToString("\n\n")

    /** [1] 요약. 기호의 뜻도 여기서 알린다 */
    private fun header(): String {
        val kinds = findings.map { it.kind } + dockerFindings.map { it.kind }
        val repositories = report.checkup.repositories.size
        if (report.nothingFound && kinds.isEmpty()) return paragraph(text.nothingFound)
        if (kinds.isEmpty()) return bold(text.noLosses(repositories))
        val counts = listOf(Severity.DANGER, Severity.CAUTION)
            .map { severity -> severity to kinds.count { it.severity == severity } }
            .filter { it.second > 0 }
            .joinToString("   ") { (severity, count) -> "${mark(severity)} ${text.label(severity)} $count" }
        val title = bold(text.losses) + "\n\n  $counts   " + gray(text.checked(repositories))
        return if (report.nothingFound) "$title\n\n${paragraph(text.nothingFound)}" else title
    }

    /** [2] 저장소나 프로젝트 하나. 같은 종류의 비밀 파일은 한 줄로 합친다 */
    private fun section(owner: Path, found: List<Finding>): Section {
        val lines = found.groupBy { if (it.path == owner) it else it.problem }.values.map { same ->
            val problem = same.first().problem
            val files = same.filter { it.path != owner }.joinToString { displayName(owner, it.path) }
            Line(problem.kind.severity, text.title(problem), files.ifEmpty { text.detail(problem) })
        }
        return Section(displayName(report.root, owner), lines.sortedBy { it.severity })
    }

    private fun dockerSection(found: List<DockerFinding>) = Section(
        "Docker",
        found.sortedBy { it.kind.severity }.map {
            val name = it.name?.let(::printable)
            Line(it.kind.severity, text.title(it.problem), listOfNotNull(name, text.detail(it.problem).ifEmpty { null }).joinToString("  "))
        },
    )

    private fun render(section: Section, width: Int) = section.lines.joinToString("\n", name(section.name).joinToString("\n") { bold(it) } + "\n") {
        "  ${mark(it.severity)} ${it.title}" + detail(it.detail, used = 4 + cellWidth(it.title), column = width + 6)
    }

    /** 제목 뒤에 붙는 내용. 줄이 바뀌면 같은 칸에서 시작하고, 자리가 좁으면 다음 줄로 내린다 */
    private fun detail(detail: String, used: Int, column: Int): String {
        if (detail.isEmpty()) return ""
        val below = window != null && window - column < minOf(MIN_DETAIL, cellWidth(detail))
        val indent = if (below) DETAIL_INDENT else column
        val lines = fold(printable(detail), indent).map { gray(it) }
        return (if (below) "\n" + " ".repeat(indent) else " ".repeat(column - used)) + lines.joinToString("\n" + " ".repeat(indent))
    }

    private fun name(name: String) = if (window == null) listOf(name) else breakLine(name, window)

    /** 단어 사이에서 나누고, 창보다 긴 이름은 글자 사이에서 나눔 */
    private fun fold(text: String, indent: Int = 0): List<String> {
        val width = window?.let { (it - indent).coerceAtLeast(2) } ?: return listOf(text)
        return foldWords(text, width).flatMap { breakLine(it, width) }
    }

    private fun paragraph(text: String) = fold(text).joinToString("\n")

    /** Git 에 없는 프로젝트. 이름마다 한 줄 */
    private fun renderPlain(projects: Set<Path>): String {
        val lines = projects.flatMap { project ->
            val name = displayName(report.root, project)
            (if (window == null) listOf(name) else breakLine(name, window - 4)).mapIndexed { index, part -> if (index == 0) "  ${mark(Severity.DANGER)} $part" else "    $part" }
        }
        return (listOf(bold(text.title(Problem.ProjectWithoutGit)) + " (${projects.size})") + lines).joinToString("\n")
    }

    /** [3] 조사하지 못한 곳. 안전하다고 오해하지 않게 어디인지 알린다 */
    private fun failures(): String? {
        val failed = failed()
        if (failed.isEmpty()) return null
        val shown = if (all) failed else failed.take(MAX_FAILURES)
        val lines = shown.map { (name, problem) -> failure(name, problem) }
        val more = if (shown.size < failed.size) listOf("  " + text.more(failed.size - shown.size)) else emptyList()
        return (fold(text.failures(failed.size)).map { bold(it) } + lines + more).joinToString("\n")
    }

    private fun failed(): List<Pair<String, Problem>> =
        report.checkup.findings.filter { it.kind == FindingKind.CHECK_FAILED }.map { displayName(report.root, it.path) to it.problem } +
            report.docker.findings.filter { it.kind == FindingKind.CHECK_FAILED }.map { (it.name ?: "Docker") to it.problem }

    private fun failure(name: String, problem: Problem): String {
        val detail = text.detail(problem)
        val reason = text.title(problem) + if (detail.isEmpty()) "" else " ($detail)"
        return "  ${mark(Severity.UNKNOWN)} $name" + detail(reason, used = 4 + cellWidth(name), column = 6 + cellWidth(name))
    }

    /** [4] 다음에 할 일, 문제마다 알아 둘 것, 조사하지 않은 곳 */
    private fun footer(): String {
        val kinds = (findings.map { it.kind } + dockerFindings.map { it.kind }).toSet()
        val notes = buildList {
            addAll(FindingKind.entries.filter { it in kinds }.mapNotNull(text::advice))
            if (!report.docker.installed) add(text.dockerNotFound)
            val skipped = report.checkup.skipped.map { displayName(report.root, it) }
            if (skipped.isNotEmpty()) add(text.skipped(if (all) skipped.joinToString() else shorten(skipped, text::more)))
            addAll(text.limits)
        }.flatMap { fold(it) }.joinToString("\n") { gray(it) }
        return if (kinds.isEmpty()) notes else "${paragraph(text.nextStep)}\n\n$notes"
    }

    private fun owner(finding: Finding) = owners.firstOrNull { finding.path.startsWith(it) } ?: finding.path

    private fun mark(severity: Severity) = when (severity) {
        Severity.DANGER -> brightRed(marks.danger)
        Severity.CAUTION -> brightYellow(marks.caution)
        Severity.UNKNOWN -> brightRed(marks.failed)
    }

    private companion object {
        const val MAX_CAUTIOUS = 10
        const val MAX_FAILURES = 10

        /** 내용에 이만큼도 못 쓰면 다음 줄로 내린다 */
        const val MIN_DETAIL = 24
        const val DETAIL_INDENT = 6
    }
}

internal class Marks(val danger: String, val caution: String, val failed: String)

/** [5] 터미널이 쓸 수 있는 기호. 없는 글자는 물음표로 나온다 */
internal fun marksFor(charset: Charset) =
    if (charset.canEncode() && charset.newEncoder().canEncode("●○×")) Marks("●", "○", "×") else Marks("!", "-", "x")

/** [6] 터미널에서 차지하는 칸. 한글과 한자는 두 칸 */
internal fun cellWidth(text: String) = text.codePoints().map { if (it in 0x1100..0x115F || it in 0x2E80..0xA4CF || it in 0xAC00..0xD7A3 || it in 0xF900..0xFAFF || it in 0xFF00..0xFF60) 2 else 1 }.sum()
