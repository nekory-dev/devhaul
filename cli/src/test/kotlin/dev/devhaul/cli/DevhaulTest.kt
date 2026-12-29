package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class DevhaulTest {
    @Test
    fun `도움말을 보여 준다`() {
        val result = Devhaul(English).test("--help")
        assertEquals(0, result.statusCode)
        assertContains(result.stdout, "Usage: devhaul")
    }

    @Test
    fun `버전과 운영체제를 보여 준다`() {
        val result = Devhaul(English).test("--version")
        assertEquals(0, result.statusCode)
        assertContains(result.stdout, Regex("""^devhaul \S+ \((Windows|macOS|Linux)\)"""))
    }

    @Test
    fun `모르는 옵션은 오류로 끝낸다`() {
        assertNotEquals(0, Devhaul(English).test("--wrong").statusCode)
    }
}
