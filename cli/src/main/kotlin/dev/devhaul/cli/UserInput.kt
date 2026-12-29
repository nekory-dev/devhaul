package dev.devhaul.cli

/** 사용자에게 묻는 방법. 시험에서는 가짜로 바꾼다. */
interface UserInput {
    /** 사람이 터미널에서 답할 수 있는지 */
    val interactive: Boolean
    fun line(prompt: String): String?

    /** 화면에 보이지 않게 입력받는다. 터미널이 아니면 표준 입력의 한 줄 */
    fun password(prompt: String): String?
}

object ConsoleInput : UserInput {
    private val console get() = System.console()?.takeIf { it.isTerminal }

    override val interactive get() = console != null

    override fun line(prompt: String): String? = console?.readLine("%s", prompt)

    override fun password(prompt: String): String? {
        val terminal = console ?: return readlnOrNull()
        return terminal.readPassword("%s", prompt)?.concatToString()
    }
}
