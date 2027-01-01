package dev.devhaul.cli

import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.input.enterRawMode
import com.github.ajalt.mordant.terminal.Terminal

/** 키를 누르며 고르는 화면. 터미널을 직접 다루지 않는다. */
interface Screen<T> {
    /** 지금 고른 것 */
    val picked: T

    /** 누른 키를 반영하고 이어서 할 일을 알림 */
    fun press(event: KeyboardEvent): Next

    /** 창에 들어가는 만큼 그림 */
    fun lines(width: Int, height: Int): List<String>

    enum class Next { CONTINUE, DONE, CANCEL }
}

/**
 * 터미널에 화면을 그리고 키를 받는다. 취소하면 null
 * - 그리는 동안 터미널의 보조 화면을 쓴다. 끝나면 원래 화면으로 돌아가므로, 창의 크기를 바꿔도 그리던 글이 남지 않는다
 */
internal fun <T> Screen<T>.show(terminal: Terminal): T? {
    val themed = Theme.fits(terminal)
    terminal.cursor.hide(showOnExit = true)
    terminal.rawPrint(OPEN)
    try {
        return terminal.enterRawMode().use { keys ->
            var next = Screen.Next.CONTINUE
            while (next == Screen.Next.CONTINUE) {
                terminal.updateSize()
                val drawn = terminal.render(lines(terminal.size.width - 2, terminal.size.height).joinToString("\n"))
                val frame = HOME + drawn.lines().joinToString("") { it + NEXT_LINE } + CLEAR_REST
                terminal.rawPrint(if (themed) Theme.START + Theme.paint(frame) else frame)
                next = press(keys.readKey())
            }
            picked.takeIf { next == Screen.Next.DONE }
        }
    } finally {
        terminal.rawPrint(if (themed) Theme.END + CLOSE else CLOSE)
        terminal.cursor.show()
    }
}

/** 보조 화면을 열고, 창보다 긴 줄이 다음 줄로 넘어가 자리가 어긋나지 않게 함 */
private const val OPEN = "\u001B[?1049h\u001B[?7l"
private const val CLOSE = "\u001B[?7h\u001B[?1049l"
private const val HOME = "\u001B[H"

/** 앞에 그린 긴 줄의 나머지를 배경색으로 지우고 다음 줄로 감 */
private const val NEXT_LINE = "\u001B[K\r\n"
private const val CLEAR_REST = "\u001B[J"
