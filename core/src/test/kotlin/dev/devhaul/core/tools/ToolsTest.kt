package dev.devhaul.core.tools

import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.tools.VersionNeed.AtLeast
import dev.devhaul.core.tools.VersionNeed.Exactly
import dev.devhaul.core.tools.VersionNeed.Unknown
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.pathString
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class ToolsTest {
    @TempDir
    lateinit var root: Path

    private fun write(path: String, text: String = "") = root.resolve(path).createParentDirectories().apply { writeText(text) }

    private var count = 0

    /** 파일 하나만 있는 프로젝트가 요구하는 버전 */
    private fun needs(file: String, text: String): List<VersionNeed> {
        val project = "p${count++}"
        write("$project/$file", text)
        return findRequirements(root.resolve(project)).map { it.version }
    }

    @Test
    fun `Gradle 과 Maven 에서 JDK 버전을 읽는다`() {
        assertEquals(listOf(Exactly(21)), needs("build.gradle", "java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }"))
        assertEquals(listOf(Exactly(17)), needs("build.gradle.kts", "// jvmToolchain(8)\nkotlin { jvmToolchain(17) }"))
        assertEquals(listOf(AtLeast(17)), needs("build.gradle", "sourceCompatibility = '17'"))
        assertEquals(listOf(AtLeast(8)), needs("build.gradle", "sourceCompatibility = JavaVersion.VERSION_1_8"))
        assertEquals(listOf(Unknown), needs("build.gradle.kts", "jvmToolchain(libs.versions.java.get().toInt())"))
        assertEquals(listOf(AtLeast(21)), needs("pom.xml", "<properties><java.version>21</java.version></properties>"))
        assertEquals(listOf(Unknown), needs("pom.xml", "<!-- <java.version>8</java.version> --><project/>"))
    }

    @Test
    fun `버전 파일을 읽는다`() {
        assertEquals(listOf(Exactly(21)), needs(".java-version", "temurin-21.0.2\n"))
        assertEquals(listOf(Exactly(8)), needs(".java-version", "1.8"))
        assertEquals(listOf(Exactly(17)), needs(".sdkmanrc", "# 설명\njava=17.0.9-tem\n"))
        assertEquals(listOf(Exactly(20)), needs(".nvmrc", "v20.11.0\n"))
        assertEquals(listOf(Unknown), needs(".nvmrc", "lts/iron"))
        assertEquals(listOf(Exactly(21), Exactly(22)), needs(".tool-versions", "java openjdk-21\nnodejs 22.1.0\npython 3.12"))
        assertEquals(listOf(Unknown), needs("package.json", "{ 깨진 파일"))
        assertEquals(listOf(Exactly(18)), needs("package.json", """{"volta":{"node":"18.2.0"},"engines":{"node":">=16"}}"""))
    }

    @Test
    fun `npm 버전 범위를 주 버전으로 비교한다`() {
        val versions = 16..24
        fun accepted(range: String) = parseRange(range).let { need -> versions.filter(need::accepts) }
        assertEquals((18..24).toList(), accepted(">=18"))
        assertEquals(listOf(18, 19, 20), accepted(">= 18.12 <21"))
        assertEquals(listOf(18, 19, 20, 21), accepted(">=18 <21.5"))
        assertEquals(listOf(20, 22, 23, 24), accepted("^20.9.0 || >=22"))
        assertEquals(listOf(20), accepted("20.x"))
        assertEquals(listOf(18, 19, 20), accepted("18 - 20"))
        assertEquals(versions.toList(), accepted("*"))
        assertEquals(Unknown, parseRange("lts"))
    }

    @Test
    fun `하위 모듈을 보고 라이브러리 폴더는 보지 않는다`() {
        write("shop/build.gradle.kts", "plugins { }")
        write("shop/api/build.gradle.kts", "kotlin { jvmToolchain(21) }")
        write("shop/web/package.json", "{}")
        write("shop/web/node_modules/lib/package.json", """{"engines":{"node":"4"}}""")
        assertEquals(setOf(Requirement(Tool.JDK, Exactly(21)), Requirement(Tool.NODE, Unknown)), findRequirements(root.resolve("shop")))
    }

    @Test
    fun `Gradle 이 내려받는 JDK 는 없어도 설치하라고 하지 않는다`() {
        write("a/settings.gradle.kts", """plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }""")
        listOf("a", "b", "c").forEach { write("$it/build.gradle.kts", "kotlin { jvmToolchain(${if (it == "c") 25 else 21}) }") }
        val checks = checkTools(listOf("a", "b", "c").map(root::resolve), InstalledTools(setOf(25), emptySet()))
        assertEquals(
            listOf(ToolState.MISSING to "b", ToolState.AUTOMATIC to "a", ToolState.INSTALLED to "c"),
            checks.map { it.state to it.projects.single().fileName.toString() },
        )
        // 설치되어 있으면 내려받게 설정했는지와 관계없이 한 줄로 보여 준다
        assertEquals(1, checkTools(listOf("a", "b").map(root::resolve), InstalledTools(setOf(21), emptySet())).size)
    }

    @Test
    fun `설치된 JDK 와 Node 를 폴더에서 찾고 JRE 는 세지 않는다`() {
        fun java(folder: String, version: String, compiler: Boolean = true) {
            write("$folder/release", "IMPLEMENTOR=\"x\"\nJAVA_VERSION=\"$version\"\n")
            if (compiler) write("$folder/bin/javac.exe") else write("$folder/bin/java.exe")
        }
        java("home/.jdks/temurin-21", "21.0.2")
        java("programs/Java/jdk8", "1.8.0_392")
        java("programs/Java/jre11", "11.0.1", compiler = false)
        java("custom", "25")
        write("nvm/v20.1.0/node.exe")
        write("nvm/v18.0.0/README")
        val environment = mapOf(
            "Path" to "\"\";;" + root.resolve("custom/bin").pathString,
            "ProgramFiles" to root.resolve("programs").pathString,
            "NVM_HOME" to root.resolve("nvm").pathString,
        )
        // 경로 구분자가 운영체제마다 달라 Path 는 Windows 에서만 나뉜다
        val expected = if (OperatingSystem.detect() == OperatingSystem.WINDOWS) setOf(8, 21, 25) else setOf(8, 21)
        assertEquals(InstalledTools(expected, setOf(20)), findInstalledTools(environment, root.resolve("home"), OperatingSystem.WINDOWS))
    }

    @Test
    fun `macOS 의 JDK 위치에서 찾는다`() {
        val jdk = "home/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home"
        write("$jdk/release", "JAVA_VERSION=\"21.0.2\"")
        write("$jdk/bin/javac")
        assertContains(findInstalledTools(emptyMap(), root.resolve("home"), OperatingSystem.MACOS).jdk, 21)
    }

    @Test
    fun `시험을 돌리는 JDK 를 찾는다`() {
        assertContains(findInstalledTools(mapOf("JAVA_HOME" to System.getProperty("java.home"))).jdk, Runtime.version().feature())
    }
}
