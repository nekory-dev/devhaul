package dev.devhaul.cli

import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.rendering.TextColors.brightCyan
import com.github.ajalt.mordant.rendering.TextColors.brightGreen
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextStyles.bold
import dev.devhaul.core.pack.Advice
import dev.devhaul.core.pack.Amount
import dev.devhaul.core.pack.PackPlan
import dev.devhaul.core.pack.ProjectStatus
import dev.devhaul.core.pack.Whereabouts
import java.nio.charset.Charset
import java.nio.file.Path

/**
 * 얼마나 가져갈지 고르는 화면. 커서를 옮기면 프로젝트마다 가져갈지 두고 갈지가 바로 바뀐다.
 * - 두고 갈 것을 맨 위에 둔다. 다 못 보여 주면 넘겨 볼 수 있다
 * - 필요해 보이는지와 이유는 따로 여는 화면에 있다
 * - [picked] 는 가져갈 프로젝트. 이어지는 목록에서 바꿀 수 있다
 *
 * @param named 사용자가 비밀 파일을 묶으라고 한 프로젝트. 두고 가라고 하지 않는다
 */
class AmountMenu(private val root: Path, private val plan: PackPlan, private val advice: Advice, named: Set<Path>, private val text: PackMessages, private val charset: Charset) :
    Screen<Set<Path>> {
    private class Option(val amount: Amount, val taking: List<Path>, val leaving: List<ProjectStatus>, val size: Long)

    private class Row(val path: Path, val name: String, val size: String)

    private val bytes = plan.projects.associateWith { project -> plan.files.filter { it.path.startsWith(project) }.sumOf { it.size } }
    private val options = Amount.entries.map { amount ->
        val leaving = advice.leaving(amount).filter { it.path !in named }
        val taking = plan.projects - leaving.map { it.path }.toSet()
        Option(amount, taking, leaving, taking.sumOf(bytes::getValue))
    }

    /** 먼저 두고 가는 것부터. 앞의 추천이 두고 가는 것은 다음 추천도 두고 가므로, 커서를 옮겨도 줄이 움직이지 않음 */
    private val rows = plan.projects.sortedBy { project -> options.indexOfFirst { option -> option.leaving.any { it.path == project } }.let { if (it < 0) options.size else it } }
        .map { Row(it, displayName(root, it), formatSize(bytes.getValue(it))) }
    private val names = rows.maxOf { cellWidth(it.name) }
    private val sizes = rows.maxOf { it.size.length }
    private val marks = marksFor(charset)
    private val arrows = arrowsFor(charset)
    private val sides = sidesFor(charset)
    private var cursor = 0
    private var top = 0
    private var page = 1
    private var reasons: ScrollScreen? = null

    /** 어느 것을 골라도 모두 가져가는지. 그러면 물을 것이 없다 */
    val trivial get() = options.all { it.leaving.isEmpty() }

    override val picked get() = options[cursor].taking.toSet()

    /** [1] 누른 키를 반영하고 이어서 할 일을 알림 */
    override fun press(event: KeyboardEvent): Screen.Next {
        if (event.ctrl) return if (event.key == "c") Screen.Next.CANCEL else Screen.Next.CONTINUE
        reasons?.let {
            if (it.press(event) == Screen.Next.CANCEL) reasons = null
            return Screen.Next.CONTINUE
        }
        when (event.key) {
            "ArrowUp" -> move(-1)
            "ArrowDown" -> move(1)
            "ArrowLeft", "PageUp" -> top = (top - page).coerceAtLeast(0)
            "ArrowRight", "PageDown" -> top += page
            in REASON_KEYS -> reasons = reasonsScreen(root, advice, text, charset)
            "Enter" -> return Screen.Next.DONE
            "Escape" -> return Screen.Next.CANCEL
        }
        return Screen.Next.CONTINUE
    }

    override fun scroll(lines: Int) = reasons?.scroll(lines) ?: run { top += lines }

    /** 추천을 옮기면 바뀌는 것이 맨 위에 있으므로 목록도 처음으로 돌림 */
    private fun move(by: Int) {
        cursor = (cursor + by).mod(options.size)
        top = 0
    }

    /**
     * [2] 창에 들어가는 만큼 그림
     * - 프로젝트의 자리는 그대로 두고, 커서를 옮기면 기호와 색만 바뀜
     * - 창이 낮으면 설명을 빼고 프로젝트를 먼저 보여 줌
     */
    override fun lines(width: Int, height: Int): List<String> {
        reasons?.let { return it.lines(width, height) }
        val option = options[cursor]
        val head = listOf(bold(fit(text.amountTitle, width)), "") + options.map { draw(it, width) } + ""
        val help = foldWords(text.amountHelp(option.amount, Advice.UNTOUCHED.toDays()), width - 2).map { gray(fit("  $it", width)) } + ""
        val lost = option.leaving.count { it.place != Whereabouts.ON_REMOTE }
        val count = listOf("", fit("  ${text.taking(option.taking.size)}   ${text.leaving(option.leaving.size)}", width)) +
            lossLines(text, lost, width) + secretsLater(option, width)
        val limit = height - 1
        val free = limit - head.size - count.size
        fun keys(vararg more: String) = keyLines(listOf((listOf(text.moveKeys(arrows)) + more + text.reasonsKey).joinToString("   "), text.pickEndKeys), width - 2).map { gray("  $it") }
        val short = keys()
        val keys = if (help.size + rows.size <= free - short.size) short else keys(text.turnKeys(sides))
        val room = free - keys.size
        val middle = if (room - help.size >= rows.size.coerceAtMost(MIN_ROWS)) help else emptyList()
        return (head + middle + projects(option, (room - middle.size).coerceAtLeast(0), width) + count + keys).take(limit)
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

    /** [3] 프로젝트마다 가져갈지. 다 못 보여 주면 지금 보이는 곳을 알림 */
    private fun projects(option: Option, room: Int, width: Int): List<String> {
        page = (if (rows.size <= room) rows.size else room - 1).coerceAtLeast(1)
        top = top.coerceIn(0, rows.size - page)
        val shown = rows.subList(top, top + page).map { draw(it, option, width) }
        return if (page == rows.size) shown else shown + gray(fit("    ${position(top, page, rows.size)}", width))
    }

    private fun draw(row: Row, option: Option, width: Int): String {
        val line = " " + nameAndSize(row.name, row.size, names, sizes, width - 4)
        return if (option.leaving.none { it.path == row.path }) "  ${brightGreen(marks.danger)}$line" else gray("  ${marks.caution}$line")
    }

    private companion object {
        /** 설명보다 먼저 보여 줄 프로젝트의 수 */
        const val MIN_ROWS = 5
    }
}

internal fun arrowsFor(charset: Charset) = "↑↓".takeIf { charset.canEncode() && charset.newEncoder().canEncode(it) }

internal fun sidesFor(charset: Charset) = "←→".takeIf { charset.canEncode() && charset.newEncoder().canEncode(it) }
