package dev.devhaul.cli

import com.github.ajalt.mordant.rendering.AnsiLevel
import com.github.ajalt.mordant.terminal.Terminal

/**
 * 고르는 화면의 색. README 의 그림과 같다.
 * - 배경을 정하면 터미널의 글자색과 어울리지 않을 수 있어 글자색도 모두 함께 정한다
 * - 배경색을 그대로 낼 수 없는 터미널이나 색을 끈 곳에서는 터미널의 색을 쓴다
 */
internal object Theme {
    private const val BACKGROUND = "48;2;15;27;30"
    private const val TEXT = "38;2;219;231;232"
    private val COLORS = mapOf(
        "90" to "38;2;139;163;167",
        "91" to "38;2;255;123;114",
        "92" to "38;2;86;211;100",
        "93" to "38;2;227;179;65",
        "96" to "38;2;79;209;197",
        "39" to TEXT,
        "0" to "0;$BACKGROUND;$TEXT",
        "" to "0;$BACKGROUND;$TEXT",
    )
    private val STYLE = Regex("\u001B\\[([0-9;]*)m")

    const val START = "\u001B[$BACKGROUND;${TEXT}m"
    const val END = "\u001B[0m"

    fun fits(terminal: Terminal) = terminal.terminalInfo.ansiLevel == AnsiLevel.TRUECOLOR

    /** 글에 든 색을 이 화면의 색으로 바꿈. 이미 정확한 색을 적은 것은 그대로 둠 */
    fun paint(text: String) = STYLE.replace(text) { style ->
        val codes = style.groupValues[1]
        if (codes.startsWith("38;") || codes.startsWith("48;")) style.value
        else "\u001B[" + codes.split(";").joinToString(";") { COLORS[it] ?: it } + "m"
    }
}
