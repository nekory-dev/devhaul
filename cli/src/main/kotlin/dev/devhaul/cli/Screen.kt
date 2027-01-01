package dev.devhaul.cli

import com.github.ajalt.mordant.animation.textAnimation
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

/** 터미널에 화면을 그리고 키를 받는다. 취소하면 null */
internal fun <T> Screen<T>.show(terminal: Terminal): T? {
    val animation = terminal.textAnimation<String> { it }
    terminal.cursor.hide(showOnExit = true)
    try {
        return terminal.enterRawMode().use { keys ->
            var next = Screen.Next.CONTINUE
            while (next == Screen.Next.CONTINUE) {
                terminal.updateSize()
                animation.update(lines(terminal.size.width - 2, terminal.size.height).joinToString("\n"))
                next = press(keys.readKey())
            }
            picked.takeIf { next == Screen.Next.DONE }
        }
    } finally {
        animation.clear()
        terminal.cursor.show()
    }
}
