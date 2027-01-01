package dev.devhaul.cli

import com.github.ajalt.mordant.rendering.AnsiLevel
import com.github.ajalt.mordant.rendering.TextColors
import com.github.ajalt.mordant.rendering.TextStyles.bold
import com.github.ajalt.mordant.terminal.Terminal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThemeTest {
    private val terminal = Terminal(ansiLevel = AnsiLevel.TRUECOLOR)
    private val style = Regex("\u001B\\[([0-9;]*)m")

    @Test
    fun `화면에 쓰는 모든 색을 배경에 맞는 색으로 바꾸고 글은 그대로 둔다`() {
        val colors = listOf(TextColors.gray, TextColors.brightRed, TextColors.brightGreen, TextColors.brightYellow, TextColors.brightCyan)
        for (color in colors) {
            val drawn = terminal.render(color("a [0m 39") + " b " + bold(color("c")))
            val painted = Theme.paint(drawn)
            assertEquals(drawn.replace(style, ""), painted.replace(style, ""))
            // 터미널마다 다르게 보이는 번호 색이 남지 않는다
            val codes = style.findAll(painted).map { it.groupValues[1] }.toList()
            assertTrue(codes.isNotEmpty() && codes.none { code -> Regex("(^|;)(3[0-7]|39|9[0-7])(;|$)").containsMatchIn(code.replace(Regex("[34]8;2;\\d+;\\d+;\\d+"), "")) }, "$codes")
        }
    }

    @Test
    fun `모두 되돌리는 코드 뒤에도 배경이 남는다`() {
        assertEquals(Theme.paint("\u001B[0m"), Theme.paint("\u001B[m"))
        assertTrue("48;2;15;27;30" in Theme.paint("a\u001B[0mb"))
    }

    @Test
    fun `정확한 색을 낼 수 없거나 색을 끈 곳에서는 쓰지 않는다`() {
        assertTrue(Theme.fits(terminal))
        for (level in AnsiLevel.entries - AnsiLevel.TRUECOLOR) assertFalse(Theme.fits(Terminal(ansiLevel = level)))
    }
}
