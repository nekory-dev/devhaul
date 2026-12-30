package dev.devhaul.core.tools

import dev.devhaul.core.tools.VersionNeed.AtLeast
import dev.devhaul.core.tools.VersionNeed.Exactly
import dev.devhaul.core.tools.VersionNeed.Unknown
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InstallationTest {
    private val none = InstalledTools(emptySet(), emptySet())

    // 실제 출력의 모양
    private val winget = Winget { command ->
        if ("OpenJS.NodeJS" in command) {
            """
            이름          장치 ID           버전
            Node.js       OpenJS.NodeJS     26.12.1
            Node.js 20    OpenJS.NodeJS.20  20.20.2
            Node.js 21    OpenJS.NodeJS.21  21.7.3
            Node.js 24    OpenJS.NodeJS.24  24.22.3
            Node.js (LTS) OpenJS.NodeJS.LTS 26.15.1
            """.trimIndent()
        } else {
            listOf(8, 17, 21, 25, 26).joinToString("\n") { "Temurin $it EclipseAdoptium.Temurin.$it.JDK $it.0.1 winget" }
        }
    }

    private fun missing(tool: Tool, vararg versions: VersionNeed) = versions.map { ToolCheck(tool, it, ToolState.MISSING, listOf(Path.of("p"))) }

    private fun plan(checks: List<ToolCheck>, installed: InstalledTools = none) = planInstall(checks, installed, winget)

    private fun jdks(vararg versions: VersionNeed) = plan(missing(Tool.JDK, *versions)).choices.map { it.second }

    @Test
    fun `적힌 버전을 고르고 겹치는 요구는 하나로 채운다`() {
        assertEquals(listOf(17, 21), jdks(AtLeast(11), Exactly(21), Exactly(17)))
        assertEquals(listOf(17), jdks(AtLeast(11)))
        assertEquals(listOf(21), jdks(Unknown))
        assertEquals(listOf(26), jdks(AtLeast(26)))
        assertEquals(listOf(InstallProblem(Tool.JDK, Exactly(12), InstallProblemKind.NOT_OFFERED)), plan(missing(Tool.JDK, Exactly(12))).problems)
    }

    @Test
    fun `쓰던 JDK 가 있으면 기본 JDK 를 바꾸지 않는다`() {
        val command = plan(missing(Tool.JDK, Exactly(21)), InstalledTools(setOf(25), emptySet())).commands.single()
        assertTrue("ADDLOCAL=FeatureMain" in command && "--no-upgrade" in command, command.toString())
        // 하나도 없으면 가장 높은 것을 기본으로 삼는다
        val commands = plan(missing(Tool.JDK, Exactly(17), Exactly(21))).commands
        assertEquals(listOf(true, false), commands.map { "ADDLOCAL=FeatureMain" in it })
    }

    @Test
    fun `Node 는 가장 많은 요구를 채우는 하나만 고르고 있던 것을 바꾸지 않는다`() {
        val needs = missing(Tool.NODE, Exactly(20), parseRange(">=20"), parseRange("^24"))
        val plan = plan(needs)
        assertEquals(listOf(Tool.NODE to 24), plan.choices)
        assertEquals(listOf(InstallProblem(Tool.NODE, Exactly(20), InstallProblemKind.OTHER_NODE)), plan.problems)
        assertEquals(listOf(Tool.NODE to 26), plan(missing(Tool.NODE, Unknown)).choices)

        val existing = plan(missing(Tool.NODE, Exactly(20)), InstalledTools(emptySet(), setOf(24)))
        assertTrue(existing.commands.isEmpty())
        assertEquals(InstallProblemKind.OTHER_NODE, existing.problems.single().kind)
    }

    @Test
    fun `apt 는 필요할 때만 sudo 를 쓰고 있던 것을 지우지 않는다`() {
        fun apt(root: Boolean) = Apt(root) { command ->
            when {
                "policy" in command -> "nodejs:\n  Installed: (none)\n  Candidate: 18.19.1+dfsg-6ubuntu5\n"
                "--query" in command -> "Name: ${command.last()}\nStatus: auto\nBest: /jvm/17/${command.last()}\nValue: /jvm/17/${command.last()}\n\nAlternative: /jvm/17\n"
                else -> "openjdk-21-jdk - OpenJDK\nopenjdk-17-jdk - OpenJDK\n"
            }
        }
        val checks = missing(Tool.JDK, Exactly(21)) + missing(Tool.NODE, Unknown)
        val commands = planInstall(checks, none, apt(root = false)).commands
        assertEquals(listOf("sudo", "apt-get", "update"), commands[0])
        assertEquals("sudo apt-get install --yes --no-remove --no-upgrade --no-install-recommends openjdk-21-jdk nodejs npm", commands[1].joinToString(" "))
        assertFalse(planInstall(checks, none, apt(root = true)).commands.flatten().contains("sudo"))

        // 쓰던 JDK 가 있으면 설치하기 전에 기본 java 를 고정한다
        val keeping = planInstall(checks, InstalledTools(setOf(17), emptySet()), apt(root = true)).commands
        assertEquals("update-alternatives --set java /jvm/17/java", keeping[0].joinToString(" "))
        assertEquals("update-alternatives --set javac /jvm/17/javac", keeping[1].joinToString(" "))
    }

    @Test
    fun `Homebrew 는 있던 것을 새 버전으로 바꾸지 않는다`() {
        val brew = Homebrew { command ->
            when {
                "--cask" in command -> "temurin@11\ntemurin@17\ntemurin@21 ✔\n"
                "search" in command -> "node@20\nnode@24\n"
                else -> """{"formulae":[{"name":"node","versions":{"stable":"26.1.0","head":null}}]}"""
            }
        }
        val commands = planInstall(missing(Tool.JDK, Exactly(17), Exactly(21)) + missing(Tool.NODE, Exactly(24)), none, brew).commands.map { it.joinToString(" ") }
        val safe = "env HOMEBREW_NO_INSTALL_UPGRADE=1 HOMEBREW_NO_INSTALLED_DEPENDENTS_CHECK=1 brew install"
        assertEquals(listOf("$safe --cask temurin@17 temurin@21", "$safe --formula node@24", "brew link node@24"), commands)
        assertEquals("$safe --formula node", planInstall(missing(Tool.NODE, Unknown), none, brew).commands.single().joinToString(" "))
    }

    @Test
    fun `앞의 명령이 실패하면 뒤의 명령을 실행하지 않는다`() {
        val ran = mutableListOf<String>()
        val plan = InstallPlan(emptyList(), listOf(listOf("a"), listOf("b")), emptyList())
        val error = assertFailsWith<InstallFailedException> { install(plan) { ran += it; 3 } }
        assertEquals(3, error.exitCode)
        assertEquals(listOf("a"), ran)
    }
}
