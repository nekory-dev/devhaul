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
class Check(private val inspectDocker: () -> DockerCheckup = ::checkDocker) : CliktCommand(name = "check") {
    private val directory by argument("folder")
        .path(mustExist = true, canBeFile = false)
        .help("조사할 폴더. 아래의 Git 저장소와 프로젝트를 모두 찾는다 (기본값: 현재 폴더)")
        .default(Path.of(""))

    override fun help(context: Context) = "지금 이 컴퓨터를 반납하면 잃는 것을 찾는다. 읽기만 하고 아무것도 바꾸지 않는다."

    override fun run() {
        val root = directory.toRealPath()
        val docker = CompletableFuture.supplyAsync(inspectDocker)
        val checkup = checkUp(root)
        val rows = rows(root, checkup, docker.join())
        echo(render(checkup, rows, docker.join().installed))
        if (nothingFound(checkup) || rows.any { it.severity == Severity.UNKNOWN }) throw ProgramResult(1)
    }
}

private class Row(val severity: Severity, val name: String, val message: String)

/** [1] 파일과 Docker 의 진단 결과를 한 목록으로 */
private fun rows(root: Path, checkup: Checkup, docker: DockerCheckup): List<Row> =
    checkup.findings.map { Row(it.kind.severity, displayName(root, it.path), it.message) } +
        docker.findings.map { Row(it.kind.severity, it.name, it.message) }

/** [2] 사람이 읽는 결과. 아직 조사하지 않는 것도 알려 안전하다고 오해하지 않게 한다 */
private fun render(checkup: Checkup, rows: List<Row>, dockerInstalled: Boolean): String = buildString {
    val (failed, losses) = rows.partition { it.severity == Severity.UNKNOWN }
    appendLine(
        when {
            nothingFound(checkup) -> "Git 저장소나 프로젝트를 찾지 못했다. 저장소 안의 폴더라면 저장소의 최상위 폴더를 지정한다."
            losses.isEmpty() -> "저장소 ${checkup.repositories.size}개에서 잃을 것을 찾지 못했다."
            else -> "지금 반납하면 잃는 것 ${losses.size}건 (저장소 ${checkup.repositories.size}개 조사)"
        },
    )
    if (failed.isNotEmpty()) appendLine("조사하지 못한 것 ${failed.size}건. 직접 확인해야 한다.")

    if (rows.isNotEmpty()) {
        appendLine()
        val width = rows.maxOf { it.name.length }
        (losses.sortedBy { it.severity } + failed).forEach {
            appendLine("[${label(it.severity)}] ${it.name.padEnd(width)}  ${it.message}")
        }
    }
    appendLine()
    append("원격과의 비교는 마지막 fetch 또는 push 기준이다.\n")
    append("비밀 파일은 이름으로만 찾는다. 내용은 읽지 않는다.\n")
    if (!dockerInstalled) append("docker 명령을 찾지 못해 Docker 는 조사하지 않았다.\n")
    append("아직 조사하지 않는 것: 저장소 밖의 비밀 파일(SSH 키 등), Docker 밖의 DB, 프로젝트로 보이지 않는 폴더, bare 저장소")
}

private fun nothingFound(checkup: Checkup) = checkup.repositories.isEmpty() && checkup.projects.isEmpty()

private fun label(severity: Severity) = when (severity) {
    Severity.DANGER -> "위험"
    Severity.CAUTION -> "주의"
    Severity.UNKNOWN -> "실패"
}

/** [3] 조사한 폴더 기준의 이름. 파일 이름의 제어 문자는 터미널을 조작할 수 있어 바꾼다 */
private fun displayName(root: Path, path: Path): String {
    val name = if (path == root) root.name.ifEmpty { root.pathString } else path.relativeTo(root).pathString
    return name.replace(Regex("""\p{Cntrl}"""), "?")
}
