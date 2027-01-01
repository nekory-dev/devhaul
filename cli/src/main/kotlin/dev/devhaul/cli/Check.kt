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
import com.github.ajalt.mordant.terminal.Terminal
import dev.devhaul.core.check.DockerCheckup
import dev.devhaul.core.check.checkDocker
import dev.devhaul.core.check.checkUp
import java.nio.charset.Charset
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.relativeTo

/** 반납 진단. 잃는 것이 있어도 진단에 성공했으면 0, 조사하지 못한 곳이 있으면 1 로 끝낸다. */
class Check(
    private val text: Messages,
    private val charset: Charset = System.out.charset(),
    private val input: UserInput = ConsoleInput,
    private val inspectDocker: () -> DockerCheckup = ::checkDocker,
) : CliktCommand(name = "check") {
    private val directory by argument("folder")
        .path(mustExist = true, canBeFile = false)
        .help(text.folderHelp)
        .default(Path.of(""))

    private val all by option("--all", help = text.allHelp).flag()
    private val json by option("--json", help = text.jsonHelp).flag()
    private val redact by option("--redact", help = text.redactHelp).flag()

    override fun help(context: Context) = text.checkHelp

    override fun run() {
        val root = directory.toRealPath()
        val inspection = CompletableFuture.supplyAsync(inspectDocker)
        val found = ProgressLine(terminal, enabled = !json, charset).use { progress ->
            val checkup = checkUp(root) { progress.show(text.progress(it)) }
            if (!inspection.isDone) progress.show(text.checkingDocker)
            Report(root, checkup, inspection.join())
        }
        val report = if (redact) Redactor().redact(found) else found
        echo(if (json) renderJson(report, devhaulVersion()) else show(report))
        if (report.nothingFound || !report.complete) throw ProgramResult(1)
    }

    /** 사람이 터미널에서 볼 때는 둘러보게 하고 요약만 남긴다. 다른 곳에 옮길 결과이거나 둘러볼 것이 없으면 글로 낸다 */
    private fun show(report: Report): String {
        val screen = CheckScreen(text, report, all, charset, terminal.windowWidth())
        val browser = CheckBrowser(text, report, charset)
        if (all || redact || browser.empty || !input.canPick(terminal)) return screen.render()
        input.pick(Headed(browser, typed(directory)), terminal)
        return screen.summary()
    }
}

/** 터미널의 너비. 파일이나 다른 프로그램으로 넘길 때는 줄을 바꾸지 않게 null */
internal fun Terminal.windowWidth(): Int? {
    if (!terminalInfo.outputInteractive) return null
    updateSize()
    // 기호를 두 칸으로 그리는 터미널이 있어 조금 남긴다
    return (size.width - 2).takeIf { it > 0 }
}

/** 네 칸 들여 써도 가장 흔한 80칸 창에 들어간다 */
private const val LINE_WIDTH = 76

/** [1] 이름을 쉼표로 이어 쓰고 길면 줄을 바꾼다. 이름 중간에서는 바꾸지 않는다 */
internal fun wrap(names: List<String>, width: Int = LINE_WIDTH): List<String> =
    names.fold(emptyList()) { lines, name ->
        val last = lines.lastOrNull()
        when {
            last == null -> listOf(name)
            cellWidth(last) + cellWidth(name) + 3 > width -> lines.dropLast(1) + "$last," + name
            else -> lines.dropLast(1) + "$last, $name"
        }
    }

/** [2] 문장을 단어 사이에서 나눈다. 너비보다 긴 단어는 그대로 둔다 */
internal fun foldWords(text: String, width: Int?): List<String> {
    if (width == null) return listOf(text)
    return text.split(' ').fold(emptyList()) { lines, word ->
        val last = lines.lastOrNull()
        when {
            last == null -> listOf(word)
            cellWidth(last) + cellWidth(word) + 1 > width -> lines.dropLast(1) + last.trimEnd() + word
            else -> lines.dropLast(1) + "$last $word"
        }
    }
}

/** [3] 조사한 폴더 기준의 이름. 파일 이름의 제어 문자는 터미널을 조작할 수 있어 바꾼다 */
internal fun displayName(root: Path, path: Path): String {
    val name = if (path == root) root.name.ifEmpty { root.pathString } else path.relativeTo(root).pathString
    return printable(name)
}

internal fun printable(name: String) = name.replace(Regex("""\p{Cntrl}"""), "?")
