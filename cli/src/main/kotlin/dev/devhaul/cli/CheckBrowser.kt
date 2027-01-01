package dev.devhaul.cli

import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.rendering.TextColors.brightCyan
import com.github.ajalt.mordant.rendering.TextColors.brightGreen
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextStyles.bold
import java.nio.charset.Charset

/** 진단 결과를 나눈 것. */
enum class CheckGroup { DANGER, CAUTION, DOCKER, FAILED }

/** @property notes 이름 옆에 적을 문제. 자리가 없으면 뒤의 것부터 뺀다 */
internal class CheckRow(val name: String, val notes: List<String>)

/**
 * 진단 결과를 둘러보는 화면. 읽기만 한다.
 * - 커서로 위험한 것, 주의할 것, Docker, 조사하지 못한 것을 오가면 아래의 목록이 바뀐다
 * - 파일 이름과 개수 같은 내용은 따로 여는 화면에 있다
 */
internal class CheckBrowser(private val text: Messages, private val report: Report, private val charset: Charset) : Screen<Unit> {
    private val whole = CheckScreen(text, report, all = true, charset)
    private val groups = CheckGroup.entries.associateWith(whole::rows).filterValues { it.isNotEmpty() }.toList()
    private val marks = marksFor(charset)
    private val arrows = arrowsFor(charset)
    private val sides = sidesFor(charset)
    private val pager = Pager()
    private var cursor = 0
    private var details: ScrollScreen? = null

    /** 보여 줄 것이 없는지 */
    val empty get() = groups.isEmpty()

    override val picked = Unit

    /** [1] 누른 키를 반영하고 이어서 할 일을 알림 */
    override fun press(event: KeyboardEvent): Screen.Next {
        if (event.ctrl) return if (event.key == "c") Screen.Next.CANCEL else Screen.Next.CONTINUE
        details?.let {
            if (it.press(event) == Screen.Next.CANCEL) details = null
            return Screen.Next.CONTINUE
        }
        when (event.key) {
            "ArrowUp" -> select(cursor - 1)
            "ArrowDown" -> select(cursor + 1)
            "ArrowLeft", "PageUp" -> pager.turn(-1)
            "ArrowRight", "PageDown" -> pager.turn(1)
            in REASON_KEYS -> details = open(groups[cursor].first)
            "Enter", "Escape" -> return Screen.Next.DONE
        }
        return Screen.Next.CONTINUE
    }

    private fun select(index: Int) {
        cursor = index.mod(groups.size)
        pager.toStart()
    }

    private fun open(group: CheckGroup) = ScrollScreen(text.group(group), text.pack, charset) { CheckScreen(text, report, all = true, charset, it).details(group) }

    override fun scroll(lines: Int) = details?.scroll(lines) ?: pager.move(lines)

    /** [2] 창에 들어가는 만큼 그림. 창이 낮으면 설명을 빼고 목록을 먼저 보여 줌 */
    override fun lines(width: Int, height: Int): List<String> {
        details?.let { return it.lines(width, height) }
        val (group, rows) = groups[cursor]
        val head = listOf(bold(fit(text.losses, width)), "") + groups.indices.map { draw(it, width) } + ""
        val help = foldWords(text.groupHelp(group), width - 2).map { gray(fit("  $it", width)) } + ""
        val limit = height - 1
        fun keys(vararg more: String) = listOf("") + keyLines(listOf((listOf(text.pack.moveKeys(arrows)) + more + text.detailsKey).joinToString("   "), text.finishKey), width - 2).map { gray("  $it") }
        val free = limit - head.size
        val short = keys()
        val fits = help.size + rows.size <= free - short.size
        val keys = if (fits) short else keys(text.pack.turnKeys(sides))
        val room = free - keys.size
        val middle = if (room - help.size >= rows.size.coerceAtMost(MIN_ROWS)) help else emptyList()
        val left = room - middle.size
        val shown = pager.show(rows, if (rows.size <= left) left else left - 1)
        val names = rows.maxOf { cellWidth(it.name) }
        val notes = rows.maxOf { cellWidth(it.notes.first()) }
        val list = shown.map { draw(it, group, names.coerceAtMost((width - 6 - notes).coerceAtLeast(MIN_NAME)), width) }
        val position = if (shown.size < rows.size) listOf(gray(fit("    ${pager.position(rows.size)}", width))) else emptyList()
        return (head + middle + list + position + keys).take(limit)
    }

    private fun draw(index: Int, width: Int): String {
        val names = groups.maxOf { cellWidth(text.group(it.first)) }
        val (group, rows) = groups[index]
        val name = text.group(group)
        val count = if (group == CheckGroup.DANGER || group == CheckGroup.CAUTION) text.projectCount(rows.size) else text.itemCount(rows.size)
        val rest = fit(" $name${" ".repeat(names - cellWidth(name))}  $count", width - 3)
        return if (index == cursor) brightCyan("> ") + brightGreen(marks.danger) + bold(brightCyan(rest)) else "  ${marks.caution}$rest"
    }

    /** 잘린 말은 다른 뜻으로 읽힐 수 있어, 문제는 다 들어가는 것만 적고 나머지는 개수로 알림 */
    private fun draw(row: CheckRow, group: CheckGroup, names: Int, width: Int): String {
        val name = if (cellWidth(row.name) <= names) row.name else fit(row.name, names - 2) + ".."
        val room = width - 6 - names
        val notes = row.notes.indices.reversed().map { last ->
            val hidden = row.notes.size - last - 1
            (row.notes.take(last + 1) + if (hidden > 0) listOf(text.more(hidden)) else emptyList()).joinToString(", ")
        }.firstOrNull { cellWidth(it) <= room }.orEmpty()
        return "  ${whole.mark(group)} $name" + if (notes.isEmpty()) "" else " ".repeat(names - cellWidth(name) + 2) + gray(notes)
    }

    private companion object {
        /** 설명보다 먼저 보여 줄 줄의 수 */
        const val MIN_ROWS = 5
        const val MIN_NAME = 12
    }
}
