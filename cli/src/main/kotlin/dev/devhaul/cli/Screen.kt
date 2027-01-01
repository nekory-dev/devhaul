package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.input.MouseEvent
import com.github.ajalt.mordant.input.MouseTracking
import com.github.ajalt.mordant.input.enterRawMode
import com.github.ajalt.mordant.rendering.TextColors.brightCyan
import com.github.ajalt.mordant.terminal.Terminal
import java.nio.file.Path
import kotlin.io.path.pathString
import kotlin.time.Duration.Companion.milliseconds

/** 키를 누르며 고르는 화면. 터미널을 직접 다루지 않는다. */
interface Screen<T> {
    /** 지금 고른 것 */
    val picked: T

    /** 누른 키를 반영하고 이어서 할 일을 알림 */
    fun press(event: KeyboardEvent): Next

    /** 마우스 휠을 굴림. 고른 것은 바꾸지 않고 목록만 넘김 */
    fun scroll(lines: Int)

    /** 창에 들어가는 만큼 그림 */
    fun lines(width: Int, height: Int): List<String>

    enum class Next { CONTINUE, DONE, CANCEL }
}

/**
 * 맨 위에 실행한 명령을 적은 화면. 보조 화면에서는 입력한 명령이 보이지 않기 때문이다.
 * - 창이 낮으면 적지 않는다
 */
internal class Headed<T>(val screen: Screen<T>, private val command: String) : Screen<T> by screen {
    override fun lines(width: Int, height: Int): List<String> {
        if (height < MIN_HEIGHT) return screen.lines(width, height)
        return listOf(brightCyan(fit("> $command", width)), "") + screen.lines(width, height - 2)
    }

    private companion object {
        const val MIN_HEIGHT = 16
    }
}

/** 화면 위에 적을 명령. 폴더를 적지 않았으면 이름만 */
internal fun CliktCommand.typed(folder: Path) = listOf("devhaul", commandName, printable(folder.pathString)).filter { it.isNotEmpty() }.joinToString(" ")

/**
 * 터미널에 화면을 그리고 키를 받는다. 취소하면 null
 * - 그리는 동안 터미널의 보조 화면을 쓴다. 끝나면 원래 화면으로 돌아가므로, 창의 크기를 바꿔도 그리던 글이 남지 않는다
 * - 키를 기다리는 동안 창의 크기를 살펴, 바뀌면 바로 다시 그린다
 */
internal fun <T> Screen<T>.show(terminal: Terminal): T? {
    val themed = Theme.fits(terminal)
    terminal.cursor.hide(showOnExit = true)
    terminal.rawPrint(OPEN)
    try {
        return terminal.enterRawMode(MouseTracking.Normal).use { keys ->
            var next = Screen.Next.CONTINUE
            while (next == Screen.Next.CONTINUE) {
                val size = terminal.updateSize()
                val drawn = terminal.render(lines(size.width - 2, size.height).joinToString("\n"))
                val frame = HOME + drawn.lines().joinToString("") { it + NEXT_LINE } + CLEAR_REST + HOME
                terminal.rawPrint(if (themed) Theme.START + Theme.paint(frame) else frame)
                while (true) {
                    val event = keys.readEventOrNull(RESIZE_CHECK)
                    val wheel = (event as? MouseEvent)?.let { if (it.wheelUp) -WHEEL_LINES else if (it.wheelDown) WHEEL_LINES else 0 } ?: 0
                    if (event is KeyboardEvent) next = press(event)
                    if (wheel != 0) scroll(wheel)
                    if (event is KeyboardEvent || wheel != 0 || terminal.updateSize() != size) break
                }
            }
            picked.takeIf { next == Screen.Next.DONE }
        }
    } finally {
        terminal.rawPrint(if (themed) Theme.END + CLOSE else CLOSE)
        terminal.cursor.show()
    }
}

/** 휠을 한 칸 굴리면 넘어가는 줄. 대부분의 프로그램과 같음 */
private const val WHEEL_LINES = 3
private val RESIZE_CHECK = 50.milliseconds

/** 보조 화면을 열고, 창보다 긴 줄이 다음 줄로 넘어가 자리가 어긋나지 않게 함 */
private const val OPEN = "\u001B[?1049h\u001B[?7l"
private const val CLOSE = "\u001B[?7h\u001B[?1049l"

/** 그린 뒤에도 커서를 맨 위에 둠. 창을 줄이면 터미널은 커서가 있는 쪽을 남기고 반대쪽을 잘라 냄 */
private const val HOME = "\u001B[H"

/** 앞에 그린 긴 줄의 나머지를 배경색으로 지우고 다음 줄로 감 */
private const val NEXT_LINE = "\u001B[K\r\n"
private const val CLEAR_REST = "\u001B[J"
