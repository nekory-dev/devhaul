package dev.devhaul.cli

import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.rendering.TextColors.brightCyan
import com.github.ajalt.mordant.rendering.TextColors.brightGreen
import com.github.ajalt.mordant.rendering.TextColors.brightRed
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
 * 얼마나 가져갈지 고르는 화면. 커서가 있는 추천으로 무엇을 가져가고 두고 가는지 바로 보여 준다.
 * - [picked] 는 가져갈 프로젝트. 이어지는 목록에서 바꿀 수 있다
 *
 * @param named 사용자가 비밀 파일을 묶으라고 한 프로젝트. 두고 가라고 하지 않는다
 */
class AmountMenu(private val root: Path, plan: PackPlan, advice: Advice, named: Set<Path>, private val text: PackMessages, charset: Charset) :
    Screen<Set<Path>> {
    private class Option(val amount: Amount, val taking: List<Path>, val leaving: List<ProjectStatus>, val size: Long)

    private val options = Amount.entries.map { amount ->
        val leaving = advice.leaving(amount).filter { it.path !in named }.sortedWith(compareBy({ it.place }, { it.lastWorked }))
        val taking = plan.projects - leaving.map { it.path }.toSet()
        val size = plan.files.filter { file -> leaving.none { file.path.startsWith(it.path) } }.sumOf { it.size }
        Option(amount, taking, leaving, size)
    }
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
     * - 창이 낮으면 설명과 가져갈 것을 빼고, 두고 갈 것을 먼저 보여 줌
     * - 다 못 보여 주면 남은 개수를 알림
     */
    override fun lines(width: Int, height: Int): List<String> {
        val option = options[cursor]
        val head = listOf(bold(fit(text.amountTitle, width)), "") + options.map { draw(it, width) } + ""
        val help = foldWords(text.amountHelp(option.amount, Advice.UNTOUCHED.toDays()), width - 2).map { gray(fit("  $it", width)) } + ""
        val names = option.taking.joinToString(", ") { displayName(root, it) }
        val taking = listOf(fit("  ${text.taking(option.taking.size)}", width), gray(fit("    $names", width)), "")
        val keys = listOf("", gray(fit("  ${text.moveKeys(arrows)}   ${text.pickEndKeys}", width)))
        val limit = height - 1
        val needed = head.size + keys.size + 1 + option.leaving.size.coerceAtMost(3)
        val middle = if (needed + help.size + taking.size <= limit) help + taking else emptyList()
        val room = (limit - head.size - middle.size - keys.size - 1).coerceAtLeast(0)
        return (head + middle + leaving(option.leaving, room, width) + keys).take(limit)
    }

    private fun draw(option: Option, width: Int): String {
        val here = option === options[cursor]
        val names = options.maxOf { cellWidth(text.amount(it.amount)) }
        val name = text.amount(option.amount)
        val rest = fit(" $name${" ".repeat(names - cellWidth(name))}  ${text.amountSize(option.taking.size, formatSize(option.size))}", width - 3)
        return if (here) brightCyan("> ") + brightGreen(marks.danger) + bold(brightCyan(rest)) else "  ${marks.caution}$rest"
    }

    /** [3] 두고 갈 것. 이 컴퓨터에만 있는 것부터, 그 안에서는 오래된 것부터 */
    private fun leaving(projects: List<ProjectStatus>, room: Int, width: Int): List<String> {
        if (projects.isEmpty()) return listOf(fit("  ${text.leavingNothing}", width))
        val shown = if (projects.size <= room) projects else projects.take((room - 1).coerceAtLeast(0))
        val names = shown.maxOfOrNull { cellWidth(displayName(root, it.path)) } ?: 0
        val dates = shown.maxOfOrNull { cellWidth(text.worked(it)) } ?: 0
        val rows = shown.map {
            val name = displayName(root, it.path)
            val worked = text.worked(it)
            val before = fit("    $name${" ".repeat(names - cellWidth(name))}  $worked${" ".repeat(dates - cellWidth(worked))}  ", width)
            val place = fit(text.place(it.place), width - cellWidth(before))
            before + if (it.place == Whereabouts.ON_REMOTE) gray(place) else brightRed(place)
        }
        val more = if (shown.size < projects.size) listOf(gray(fit("    ${text.more(projects.size - shown.size)}", width))) else emptyList()
        return listOf(fit("  ${text.leaving(projects.size)}", width)) + rows + more
    }
}

internal fun arrowsFor(charset: Charset) = "↑↓".takeIf { charset.canEncode() && charset.newEncoder().canEncode(it) }
