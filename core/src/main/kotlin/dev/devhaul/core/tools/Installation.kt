package dev.devhaul.core.tools

import java.io.IOException

enum class InstallProblemKind {
    /** 설치 도구가 이 버전을 제공하지 않음 */
    NOT_OFFERED,

    /** 다른 버전의 Node.js 가 이미 있음. 설치하면 그 버전이 바뀌므로 하지 않음 */
    OTHER_NODE,
}

data class InstallProblem(val tool: Tool, val version: VersionNeed, val kind: InstallProblemKind)

/** @property commands 차례로 실행할 명령. 비어 있으면 설치할 것이 없음 */
data class InstallPlan(val choices: List<Pair<Tool, Int>>, val commands: List<List<String>>, val problems: List<InstallProblem>)

/**
 * [1] 없는 도구를 설치할 계획. 아무것도 설치하지 않음
 * - 정확한 버전부터 고르고, 범위로 적힌 요구는 이미 고른 버전으로 되면 더 설치하지 않음
 */
fun planInstall(checks: List<ToolCheck>, installed: InstalledTools, manager: PackageManager): InstallPlan {
    val missing = checks.filter { it.state == ToolState.MISSING }
    if (missing.isEmpty()) return InstallPlan(emptyList(), emptyList(), emptyList())
    val offer = manager.offer()
    val problems = mutableListOf<InstallProblem>()

    val jdk = sortedSetOf<Int>()
    fun needs(tool: Tool) = missing.filter { it.tool == tool }.map { it.version }.sortedBy { it !is VersionNeed.Exactly }
    needs(Tool.JDK).forEach { need ->
        if (jdk.any(need::accepts)) return@forEach
        val choice = chooseJdk(need, offer.jdk.keys)
        if (choice != null) jdk.add(choice) else problems.add(InstallProblem(Tool.JDK, need, InstallProblemKind.NOT_OFFERED))
    }

    // Node.js 는 한 컴퓨터에 하나만 설치된다. 가장 많은 요구를 채우는 버전을 고른다
    val nodeNeeds = needs(Tool.NODE)
    val node = offer.node.keys.filter { major -> nodeNeeds.any { it.accepts(major) } }
        .maxWithOrNull(compareBy({ major -> nodeNeeds.count { it.accepts(major) } }, { it % 2 == 0 }, { it }))
        .takeIf { installed.node.isEmpty() }
    nodeNeeds.filterNot { node != null && it.accepts(node) }.forEach { need ->
        val offered = offer.node.keys.any(need::accepts)
        problems.add(InstallProblem(Tool.NODE, need, if (offered) InstallProblemKind.OTHER_NODE else InstallProblemKind.NOT_OFFERED))
    }

    val choices = jdk.map { Tool.JDK to it } + listOfNotNull(node?.let { Tool.NODE to it })
    val commands = if (choices.isEmpty()) {
        emptyList()
    } else {
        manager.commands(jdk.associateWith(offer.jdk::getValue), node?.let(offer.node::getValue), if (installed.jdk.isEmpty()) jdk.lastOrNull() else null)
    }
    return InstallPlan(choices, commands, problems)
}

/**
 * [2] 요구에 맞는 JDK. 오래 지원하는 버전 중에서 고름
 * - "이상" 은 가장 낮은 버전. 오래된 Gradle 은 새 JDK 에서 실행되지 않음
 * - 버전을 모르면 21. 요즘 쓰는 빌드 도구 대부분이 지원함
 */
private fun chooseJdk(need: VersionNeed, offered: Set<Int>): Int? = when (need) {
    is VersionNeed.Exactly -> need.major.takeIf { it in offered }
    VersionNeed.Unknown -> 21.takeIf { it in offered } ?: offered.filter { it in LONG_TERM }.maxOrNull()
    else -> offered.filter(need::accepts).minWithOrNull(compareBy({ it !in LONG_TERM }, { it }))
}

private val LONG_TERM = setOf(8, 11, 17, 21, 25)

/** 설치 명령이 실패함. 뒤의 명령은 실행하지 않았다 */
class InstallFailedException(val command: List<String>, val exitCode: Int?) : Exception("failed ($exitCode): ${command.joinToString(" ")}")

/** [3] 계획한 명령을 터미널에 연결해 실행. 관리자 확인과 약관은 설치 도구가 직접 묻는다 */
fun install(plan: InstallPlan, run: (List<String>) -> Int = ::runInTerminal) = plan.commands.forEach { command ->
    val exitCode = try {
        run(command)
    } catch (e: IOException) {
        throw InstallFailedException(command, null)
    }
    if (exitCode != 0) throw InstallFailedException(command, exitCode)
}

private fun runInTerminal(command: List<String>) = ProcessBuilder(command).inheritIO().start().waitFor()
