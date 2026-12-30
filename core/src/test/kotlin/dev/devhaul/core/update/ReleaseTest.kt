package dev.devhaul.core.update

import dev.devhaul.core.OperatingSystem.LINUX
import dev.devhaul.core.OperatingSystem.MACOS
import dev.devhaul.core.OperatingSystem.WINDOWS
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseTest {
    @TempDir
    lateinit var folder: Path

    private val hash = "a".repeat(64)

    @Test
    fun `해시 목록에서 이 컴퓨터용 파일의 버전을 찾는다`() {
        folder.resolve("SHA256SUMS").writeText("$hash  devhaul-0.10.2-linux-x64.tar.gz\n$hash *devhaul-0.10.1-windows-x64.zip\n")
        val url = folder.toUri().toString().trimEnd('/')
        assertEquals("0.10.2", findLatestVersion(LINUX, url))
        assertEquals("0.10.1", findLatestVersion(WINDOWS, url))
        assertNull(findLatestVersion(MACOS, url))
        assertFailsWith<IOException> { findLatestVersion(LINUX, "$url/none") }
    }

    @Test
    fun `해시 목록이 아닌 응답에서는 찾지 않는다`() {
        assertNull(versionIn("<html>devhaul-1.0.0-linux-x64.tar.gz</html>", LINUX))
        assertNull(versionIn("$hash  devhaul-1.0.0;x-linux-x64.tar.gz", LINUX))
    }

    @Test
    fun `버전을 숫자로 비교한다`() {
        assertTrue(isNewer("0.10.0", than = "0.9.9"))
        assertTrue(isNewer("1.0.0", than = "0.99.0"))
        assertFalse(isNewer("0.1.0", than = "0.1.0"))
        assertFalse(isNewer("0.1.0", than = "0.1.1"))
        assertFalse(isNewer("0.1.0", than = "0.1.0-SNAPSHOT"))
    }

    @Test
    fun `프로그램의 위치에서 설치 폴더를 찾는다`() {
        val root = folder.resolve("devhaul")
        assertEquals(root, installFolder(root.resolve("devhaul.exe"), WINDOWS))
        assertEquals(root, installFolder(root.resolve("devhaul/bin/devhaul"), LINUX))
        assertEquals(root, installFolder(root.resolve("devhaul.app/Contents/MacOS/devhaul"), MACOS))
        assertNull(installFolder(root.resolve("java"), LINUX))
    }

    @Test
    fun `설치 스크립트와 같은 폴더를 쓴다`() {
        assertEquals(Path.of("h", ".local", "share", "devhaul"), defaultInstallFolder(LINUX, mapOf("HOME" to "h")))
        assertEquals(Path.of("l", "Programs", "devhaul"), defaultInstallFolder(WINDOWS, mapOf("LOCALAPPDATA" to "l")))
        assertEquals(Path.of("x"), defaultInstallFolder(MACOS, mapOf("DEVHAUL_INSTALL_DIR" to "x", "HOME" to "h")))
    }
}
