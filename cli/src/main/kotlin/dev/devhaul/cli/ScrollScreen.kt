package dev.devhaul.cli

import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextStyles.bold
import java.nio.charset.Charset

/**
 * 긴 글을 넘겨 보는 화면. 읽기만 하고, 닫으면 고르던 화면으로 돌아간다.
 *
 * @param body 너비에 맞춰 나눈 줄
 */
class ScrollScreen(private val title: String, private val text: PackMessages, charset: Charset, private val body: (Int) -> List<String>) : Screen<Unit> {
    private val arrows = arrowsFor(charset)
    private val pager = Pager()
    private var drawn: Pair<Int, List<String>>? = null

    override val picked = Unit

    /** [1] 누른 키를 반영함. 닫는 키는 CANCEL 로 알림 */
    override fun press(event: KeyboardEvent): Screen.Next {
        when (event.key) {
            "ArrowUp" -> pager.move(-1)
            "ArrowDown" -> pager.move(1)
            "ArrowLeft", "PageUp" -> pager.turn(-1)
            "ArrowRight", "PageDown", " " -> pager.turn(1)
            "Home" -> pager.toStart()
            "End" -> pager.toEnd()
            "Escape", "Enter", in REASON_KEYS -> return Screen.Next.CANCEL
        }
        return Screen.Next.CONTINUE
    }

    override fun scroll(lines: Int) = pager.move(lines)

    /** [2] 창에 들어가는 만큼 그림 */
    override fun lines(width: Int, height: Int): List<String> {
        val body = drawn?.takeIf { it.first == width }?.second ?: body(width).also { drawn = width to it }
        val keys = keyLines(listOf(text.scrollKeys(arrows), text.backKey), width - 2).map { gray("  $it") }
        val shown = pager.show(body, height - keys.size - 5)
        val position = if (shown.size < body.size) gray(fit("  ${pager.position(body.size)}", width)) else ""
        return (listOf(bold(fit(title, width)), "") + shown + position + keys).take(height - 1)
    }
}

/** 목록에서 지금 보이는 곳. */
internal class Pager {
    private var top = 0
    private var page = 1

    fun move(lines: Int) {
        top += lines
    }

    fun turn(pages: Int) = move(pages * page)

    fun toStart() {
        top = 0
    }

    fun toEnd() {
        top = Int.MAX_VALUE - page
    }

    /** 들어가는 만큼 잘라 냄. 끝을 넘었으면 끝에 맞춤 */
    fun <T> show(rows: List<T>, room: Int): List<T> {
        page = room.coerceIn(1, rows.size.coerceAtLeast(1))
        top = top.coerceIn(0, (rows.size - page).coerceAtLeast(0))
        return rows.drop(top).take(page)
    }

    fun position(all: Int) = position(top, page, all)
}
