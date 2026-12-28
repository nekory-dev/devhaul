package dev.devhaul.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class OperatingSystemTest {
    @Test
    fun `JVM 이 알려 주는 이름으로 운영체제를 구분한다`() {
        assertEquals(OperatingSystem.WINDOWS, OperatingSystem.detect("Windows 11"))
        assertEquals(OperatingSystem.MACOS, OperatingSystem.detect("Mac OS X"))
        assertEquals(OperatingSystem.LINUX, OperatingSystem.detect("Linux"))
    }

    @Test
    fun `Darwin 처럼 win 이 들어간 이름을 Windows 로 착각하지 않는다`() {
        assertNull(OperatingSystem.detect("Darwin"))
    }

    @Test
    fun `지원하지 않는 이름은 추측하지 않는다`() {
        assertNull(OperatingSystem.detect("FreeBSD"))
    }

    @Test
    fun `시험을 돌리는 컴퓨터의 운영체제를 알아낸다`() {
        assertNotNull(OperatingSystem.detect())
    }
}
