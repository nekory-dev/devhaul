package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.types.path
import dev.devhaul.core.check.Checkup
import dev.devhaul.core.check.Severity
import dev.devhaul.core.check.checkUp
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.relativeTo

/** 반납 진단. 잃는 것이 있어도 진단에 성공했으면 0, 조사하지 못한 곳이 있으면 1 로 끝낸다. */
class Check : CliktCommand(name = "check") {
    private val directory by argument("folder")
        .path(mustExist = true, canBeFile = false)
        .help("조사할 폴더. 아래의 Git 저장소와 프로젝트를 모두 찾는다 (기본값: 현재 폴더)")
        .default(Path.of(""))

    override fun help(context: Context) = "지금 이 컴퓨터를 반납하면 잃는 것을 찾는다. 읽기만 하고 아무것도 바꾸지 않는다."

    override fun run() {
        val root = directory.toRealPath()
        val checkup = checkUp(root)
        echo(render(root, checkup))
        if (nothingFound(checkup) || !checkup.complete) throw ProgramResult(1)
    }
}

/** [1] 사람이 읽는 결과. 아직 조사하지 않는 것도 알려 안전하다고 오해하지 않게 한다 */
internal fun render(root: Path, checkup: Checkup): String = buildString {
    val (failed, losses) = checkup.findings.partition { it.kind.severity == Severity.UNKNOWN }
    appendLine(
        when {
            nothingFound(checkup) -> "Git 저장소나 프로젝트를 찾지 못했다. 저장소 안의 폴더라면 저장소의 최상위 폴더를 지정한다."
            losses.isEmpty() -> "저장소 ${checkup.repositories.size}개에서 잃을 것을 찾지 못했다."
            else -> "지금 반납하면 잃는 것 ${losses.size}건 (저장소 ${checkup.repositories.size}개 조사)"
        },
    )
    if (failed.isNotEmpty()) appendLine("조사하지 못한 것 ${failed.size}건. 직접 확인해야 한다.")

    val findings = losses.sortedBy { it.kind.severity } + failed
    if (findings.isNotEmpty()) {
        appendLine()
        val names = findings.map { displayName(root, it.path) }
        val width = names.maxOf { it.length }
        findings.zip(names).forEach { (finding, name) ->
            appendLine("[${label(finding.kind.severity)}] ${name.padEnd(width)}  ${finding.message}")
        }
    }
    appendLine()
    append("원격과의 비교는 마지막 fetch 또는 push 기준이다.\n")
    append("비밀 파일은 이름으로만 찾는다. 내용은 읽지 않는다.\n")
    append("아직 조사하지 않는 것: 저장소 밖의 비밀 파일(SSH 키 등), Docker 의 DB, 프로젝트로 보이지 않는 폴더, bare 저장소")
}

private fun nothingFound(checkup: Checkup) = checkup.repositories.isEmpty() && checkup.projects.isEmpty()

private fun label(severity: Severity) = when (severity) {
    Severity.DANGER -> "위험"
    Severity.CAUTION -> "주의"
    Severity.UNKNOWN -> "실패"
}

/** [2] 조사한 폴더 기준의 이름. 파일 이름의 제어 문자는 터미널을 조작할 수 있어 바꾼다 */
private fun displayName(root: Path, path: Path): String {
    val name = if (path == root) root.name.ifEmpty { root.pathString } else path.relativeTo(root).pathString
    return name.replace(Regex("""\p{Cntrl}"""), "?")
}
