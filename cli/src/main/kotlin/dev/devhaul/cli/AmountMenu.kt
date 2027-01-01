package dev.devhaul.cli

import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.rendering.TextColors.brightCyan
import com.github.ajalt.mordant.rendering.TextColors.brightGreen
import com.github.ajalt.mordant.rendering.TextColors.brightRed
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextStyles.bold
import dev.devhaul.core.pack.Advice
import dev.devhaul.core.pack.Amount
import dev.devhaul.core.pack.Mark
import dev.devhaul.core.pack.PackPlan
import dev.devhaul.core.pack.ProjectStatus
import dev.devhaul.core.pack.Whereabouts
import java.nio.charset.Charset
import java.nio.file.Path

/**
 * 얼마나 가져갈지 고르는 화면. 커서를 옮기면 프로젝트마다 가져갈지 두고 갈지가 바로 바뀐다.
 * - [picked] 는 가져갈 프로젝트. 이어지는 목록에서 바꿀 수 있다
 *
 * @param named 사용자가 비밀 파일을 묶으라고 한 프로젝트. 두고 가라고 하지 않는다
 */
class AmountMenu(root: Path, private val plan: PackPlan, private val advice: Advice, named: Set<Path>, private val text: PackMessages, charset: Charset) :
    Screen<Set<Path>> {
    private class Option(val amount: Amount, val taking: List<Path>, val leaving: List<ProjectStatus>, val size: Long)

    private class Row(val path: Path, val name: String, val size: String)

    private val bytes = plan.projects.associateWith { project -> plan.files.filter { it.path.startsWith(project) }.sumOf { it.size } }
    private val rows = plan.projects.map { Row(it, displayName(root, it), formatSize(bytes.getValue(it))) }
    private val names = rows.maxOf { cellWidth(it.name) }
    private val sizes = rows.maxOf { it.size.length }
    private val options = Amount.entries.map { amount ->
        val leaving = advice.leaving(amount).filter { it.path !in named }
        val taking = plan.projects - leaving.map { it.path }.toSet()
        Option(amount, taking, leaving, taking.sumOf(bytes::getValue))
    }
    private val changing = options.flatMap { it.leaving }.map { it.path }.toSet()
    private val marks = marksFor(charset)
    private val arrows = arrowsFor(charset)
    private var cursor = 0

    /** 어느 것을 골라도 모두 가져가는지. 그러면 물을 것이 없다 */
    val trivial get() = options.all { it.leaving.isEmpty() }

    override val picked get() = options[cursor].taking.toSet()

    /** [1] 누른 키를 반영하고 이어서 할 일을 알림 */
    override fun press(event: KeyboardEvent): Screen.Next {
        if (event.ctrl) return if (event.key == "c") Screen.Next.CANCEL else Screen.Next.CONTINUE
        when (event.key) {
            "ArrowUp" -> cursor = (cursor - 1).mod(options.size)
            "ArrowDown" -> cursor = (cursor + 1).mod(options.size)
            "Enter" -> return Screen.Next.DONE
            "Escape" -> return Screen.Next.CANCEL
        }
        return Screen.Next.CONTINUE
    }

    /**
     * [2] 창에 들어가는 만큼 그림
     * - 프로젝트의 자리는 그대로 두고, 커서를 옮기면 기호와 색만 바뀜
     * - 창이 낮으면 설명을 빼고 프로젝트를 먼저 보여 줌
     */
    override fun lines(width: Int, height: Int): List<String> {
        val option = options[cursor]
        val head = listOf(bold(fit(text.amountTitle, width)), "") + options.map { draw(it, width) } + ""
        val help = foldWords(text.amountHelp(option.amount, Advice.UNTOUCHED.toDays()), width - 2).map { gray(fit("  $it", width)) } + ""
        val count = listOf("", fit("  ${text.taking(option.taking.size)}   ${text.leaving(option.leaving.size)}", width)) + secretsLater(option, width)
        val keys = gray(fit("  ${text.moveKeys(arrows)}   ${text.pickEndKeys}", width))
        val limit = height - 1
        val free = limit - head.size - count.size - 1
        val middle = if (free - help.size >= rows.size.coerceAtMost(MIN_ROWS)) help else emptyList()
        return (head + middle + projects(option, (free - middle.size).coerceAtLeast(0), width) + count + keys).take(limit)
    }

    /** 비밀 파일은 여기서 고르지 않는다. 전부를 골라도 들어가지 않으므로 알려 줌 */
    private fun secretsLater(option: Option, width: Int): List<String> {
        val secrets = plan.secrets.count { secret -> option.taking.any { secret.path.startsWith(it) } }
        return if (secrets == 0) emptyList() else listOf(gray(fit("  ${text.secretsLater(secrets)}", width)))
    }

    private fun draw(option: Option, width: Int): String {
        val here = option === options[cursor]
        val names = options.maxOf { cellWidth(text.amount(it.amount)) }
        val name = text.amount(option.amount)
        val rest = fit(" $name${" ".repeat(names - cellWidth(name))}  ${text.amountSize(option.taking.size, formatSize(option.size))}", width - 3)
        return if (here) brightCyan("> ") + brightGreen(marks.danger) + bold(brightCyan(rest)) else "  ${marks.caution}$rest"
    }

    /**
     * [3] 프로젝트마다 가져갈지. 이어지는 목록과 같은 모양
     * - 다 못 보여 주면 추천에 따라 바뀌는 것을 앞에 두고, 나머지는 개수만 알림
     */
    private fun projects(option: Option, room: Int, width: Int): List<String> {
        if (rows.size <= room) return rows.map { draw(it, option, width) }
        val shown = rows.sortedBy { it.path !in changing }.take((room - 1).coerceAtLeast(0))
        return shown.map { draw(it, option, width) } + gray(fit("    ${text.more(rows.size - shown.size)}", width))
    }

    private fun draw(row: Row, option: Option, width: Int): String {
        val line = " ${row.name}${" ".repeat(names - cellWidth(row.name))}  ${row.size.padStart(sizes)}"
        val status = advice.projects.firstOrNull { it.path == row.path }
        // 이유는 길 수 있어 잘려도 되는 맨 뒤에 둔다
        val why = status?.let { "  ${padded(text.mark(advice.mark(it)))}  ${text.reasons(it)}" }.orEmpty()
        if (option.leaving.none { it.path == row.path }) {
            val taken = fit(line, width - 3)
            return "  ${brightGreen(marks.danger)}$taken${gray(fit(why, width - 3 - cellWidth(taken)))}"
        }
        val before = fit("  ${marks.caution}$line  ", width)
        val place = fit(status?.let { text.place(it.place) }.orEmpty(), width - cellWidth(before))
        val rest = gray(fit(why, width - cellWidth(before) - cellWidth(place)))
        return gray(before) + (if (status?.place == Whereabouts.ON_REMOTE) gray(place) else brightRed(place)) + rest
    }

    /** 이유가 한 줄로 서게 표시의 너비를 맞춤 */
    private fun padded(mark: String) = mark + " ".repeat(Mark.entries.maxOf { cellWidth(text.mark(it)) } - cellWidth(mark))

    private companion object {
        /** 설명보다 먼저 보여 줄 프로젝트의 수 */
        const val MIN_ROWS = 5
    }
}

internal fun arrowsFor(charset: Charset) = "↑↓".takeIf { charset.canEncode() && charset.newEncoder().canEncode(it) }
