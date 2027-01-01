package dev.devhaul.cli

import com.github.ajalt.mordant.input.KeyboardEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeadedTest {
    private class Plain : Screen<Int> {
        override var picked = 0
        override fun press(event: KeyboardEvent): Screen.Next {
            picked++
            return Screen.Next.DONE
        }
        override fun scroll(lines: Int) {
            picked += lines
        }
        override fun lines(width: Int, height: Int) = List(height - 1) { "$it" }
    }

    private fun Screen<*>.text(width: Int, height: Int) = lines(width, height).map { it.replace(Regex("\u001B\\[[0-9;]*m"), "") }

    @Test
    fun `맨 위에 실행한 명령을 적고 나머지는 그대로 넘긴다`() {
        val screen = Headed(Plain(), "devhaul check projects")
        assertEquals(listOf("> devhaul check projects", "", "0"), screen.text(80, 24).take(3))
        assertEquals(Screen.Next.DONE, screen.press(KeyboardEvent("Enter")))
        assertEquals(1, screen.picked)
        screen.scroll(3)
        assertEquals(4, screen.picked)
    }

    @Test
    fun `창을 넘치지 않고 창이 낮으면 명령을 적지 않는다`() {
        val screen = Headed(Plain(), "devhaul check " + "긴이름".repeat(20))
        for (height in 4..40) for (width in listOf(20, 41, 80)) {
            val lines = screen.text(width, height)
            assertTrue(lines.size < height && lines.all { cellWidth(it) <= width })
            assertEquals(height >= 16, lines.first().startsWith(">"))
        }
    }
}
