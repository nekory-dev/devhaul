package dev.devhaul.cli

import com.github.ajalt.clikt.testing.test
import dev.devhaul.core.tools.InstalledTools
import dev.devhaul.core.tools.Offer
import dev.devhaul.core.tools.PackageManager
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

    private val installed = InstalledTools(jdk = setOf(25), node = setOf(22))

    private class Answer(private val line: String?, override val interactive: Boolean = true) : UserInput {
        override fun line(prompt: String) = line
        override fun password(prompt: String) = null
    }

    private object FakeManager : PackageManager {
        override fun offer() = Offer(mapOf(17 to "jdk-17", 21 to "jdk-21"), emptyMap())
        override fun commands(jdk: Map<Int, String>, node: String?, firstJdk: Int?) = listOf(listOf("get") + jdk.values)
    }

    private fun tools(vararg args: String, input: UserInput = Answer(null), system: ToolSystem = ToolSystem({ installed }, { FakeManager }, { 0 })) =
        Tools(Korean, input, system, Charsets.UTF_8).test(listOf(root.pathString) + args)

    @Test
    fun `허락한 뒤에만 설치하고 정말 있는지 다시 확인한다`() {
        root.resolve("shop/build.gradle").createParentDirectories().writeText("java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }")
        var now = installed
        val ran = mutableListOf<List<String>>()
        fun install(answer: Answer, works: Boolean) = tools("--install", input = answer, system = ToolSystem({ now }, { FakeManager }, {
            ran += it
            if (works) now = now.copy(jdk = now.jdk + 21)
            0
        }))
        assertContains(install(Answer("n"), true).stdout, "아무것도 설치하지 않았다")
        assertContains(install(Answer(null, interactive = false), true).stdout, "--yes")
        assertTrue(ran.isEmpty())

        // 설치 도구가 성공했다고 해도 없으면 실패이다
        assertEquals(1, install(Answer("y"), works = false).statusCode)
        val result = install(Answer("y"), works = true)
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "    get jdk-21")
        assertContains(result.stdout, "● JDK 21  있음")
    }

    @Test
    fun `명령이 실패하거나 설치 도구가 없으면 알린다`() {
        root.resolve("shop/build.gradle").createParentDirectories().writeText("java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }")
        val failed = tools("--install", "--yes", system = ToolSystem({ installed }, { FakeManager }, { 5 }))
        assertEquals(1, failed.statusCode)
        assertContains(failed.stdout, "코드 5")
        val none = tools("--install", "--yes", system = ToolSystem({ installed }, { null }, { 0 }))
        assertEquals(1, none.statusCode)
        assertContains(none.stdout, "여기서는 설치할 수 없다")
    }

    @Test
    fun `없는 도구를 먼저 보여 준다`() {
        mapOf(
            "blog/build.gradle.kts" to "kotlin { jvmToolchain(25) }",
            "shop/build.gradle" to "java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }",
            "web/package.json" to """{"engines":{"node":">=20"}}""",
        ).forEach { (path, text) -> root.resolve(path).createParentDirectories().writeText(text) }
        val result = tools()
        assertEquals(0, result.statusCode, result.output)
        assertContains(result.stdout, "  × JDK 21  없음\n      shop\n  ● JDK 25  있음\n      blog\n  ● Node.js >=20  있음\n      web")
    }

    @Test
    fun `프로젝트가 없으면 1 로 끝낸다`() {
        val result = tools()
        assertEquals(1, result.statusCode)
        assertTrue("찾지 못했다" in result.stdout)
    }
}
