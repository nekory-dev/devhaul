package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import dev.devhaul.core.tools.InstalledTools
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ToolsTest {
    @TempDir
    lateinit var root: Path

    private fun tools() = Tools(Korean) { InstalledTools(jdk = setOf(25), node = setOf(22)) }.test(listOf(root.pathString))

    @Test
    fun `없는 도구를 먼저 보여 준다`() {
        mapOf(
            "blog/build.gradle.kts" to "kotlin { jvmToolchain(25) }",
            "shop/build.gradle" to "java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }",
            "web/package.json" to """{"engines":{"node":">=20"}}""",
        ).forEach { (path, text) -> root.resolve(path).createParentDirectories().writeText(text) }
        val result = tools()
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "[없음] JDK 21\n    shop\n[있음] JDK 25\n    blog\n[있음] Node.js >=20\n    web")
    }

    @Test
    fun `프로젝트가 없으면 1 로 끝낸다`() {
        val result = tools()
        assertEquals(1, result.statusCode)
        assertTrue("찾지 못했다" in result.stdout)
    }
}
