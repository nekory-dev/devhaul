package dev.devhaul.cli

import com.github.ajalt.mordant.input.enterRawModeOrNull
import com.github.ajalt.mordant.terminal.Terminal

/** 사용자에게 묻는 방법. 시험에서는 가짜로 바꾼다. */
interface UserInput {
    /** 사람이 터미널에서 답할 수 있는지 */
    val interactive: Boolean
    fun line(prompt: String): String?

    /** 화면에 보이지 않게 입력받는다. 터미널이 아니면 표준 입력의 한 줄 */
    fun password(prompt: String): String?

    /** 목록에서 고를 수 있는 터미널인지 */
    fun canPick(terminal: Terminal) = false

    /** 화면에서 고르게 한다. 취소하면 null */
    fun <T> pick(screen: Screen<T>, terminal: Terminal): T? = screen.picked
}

object ConsoleInput : UserInput {
    private val console get() = System.console()?.takeIf { it.isTerminal }

    override val interactive get() = console != null

    override fun line(prompt: String): String? = console?.readLine("%s", prompt)

    override fun password(prompt: String): String? {
        val terminal = console ?: return readlnOrNull()
        return terminal.readPassword("%s", prompt)?.concatToString()
    }

    /** 키를 하나씩 읽을 수 없는 터미널에서는 고르지 않고 옵션만 쓴다 */
    override fun canPick(terminal: Terminal) = interactive && terminal.enterRawModeOrNull()?.close() != null

    override fun <T> pick(screen: Screen<T>, terminal: Terminal) = screen.show(terminal)
}
