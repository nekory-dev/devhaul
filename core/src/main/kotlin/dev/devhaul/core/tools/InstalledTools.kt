package dev.devhaul.core.tools

import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.process.runProcess
import java.io.File
import java.io.IOException
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.TimeoutException
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.readLines

/** 이 컴퓨터에 설치된 주 버전. */
data class InstalledTools(val jdk: Set<Int>, val node: Set<Int>) {
    fun versions(tool: Tool) = when (tool) {
        Tool.JDK -> jdk
        Tool.NODE -> node
    }
}

enum class ToolState { MISSING, AUTOMATIC, INSTALLED }

/** @property projects 이 도구가 필요한 프로젝트 */
data class ToolCheck(val tool: Tool, val version: VersionNeed, val state: ToolState, val projects: List<Path>)

/** [1] 프로젝트가 요구하는 도구가 설치되어 있는지. 없는 것부터 */
fun checkTools(projects: List<Path>, installed: InstalledTools): List<ToolCheck> =
    projects.flatMap { project -> findRequirements(project).map { Triple(it.tool, it.version, state(it, installed)) to project } }
        .groupBy({ it.first }, { it.second })
        .map { (key, users) -> ToolCheck(key.first, key.second, key.third, users.sorted()) }
        .sortedWith(compareBy({ it.state }, { it.tool }, { it.projects.first() }))

private fun state(requirement: Requirement, installed: InstalledTools) = when {
    installed.versions(requirement.tool).any(requirement.version::accepts) -> ToolState.INSTALLED
    requirement.automatic -> ToolState.AUTOMATIC
    else -> ToolState.MISSING
}

/**
 * [2] 설치된 JDK 와 Node.js 찾기
 * - 흔히 설치되는 폴더와 PATH 를 봄. 설치하거나 바꾸지 않음
 */
fun findInstalledTools(
    environment: Map<String, String> = System.getenv(),
    home: Path = Path.of(System.getProperty("user.home")),
    system: OperatingSystem? = OperatingSystem.detect(),
): InstalledTools {
    val windows = system == OperatingSystem.WINDOWS
    val variables = Variables(environment, windows)
    val nodes = buildList {
        addAll(children(home.resolve(".nvm/versions/node")))
        variables["NVM_HOME"]?.let(::folder)?.let { addAll(children(it)) }
        // 방금 설치해 이 터미널의 PATH 에 아직 없는 것도 찾는다
        if (windows) variables["ProgramFiles"]?.let(::folder)?.let { add(it.resolve("nodejs")) }
        if (system == OperatingSystem.MACOS) addAll(HOMEBREW.flatMap { children(Path.of(it)) }.filter { it.name.startsWith("node@") })
    }.filter { it.resolve("node.exe").exists() || it.resolve("bin/node").exists() }
        .mapNotNull { if (it.name == "nodejs") nodeVersion(it.resolve("node.exe")) else major(it.name.removePrefix("node@")) }
    val current = variables.path.map { it.resolve(executable("node", windows)) }.firstOrNull { it.exists() }?.let(::nodeVersion)
    return InstalledTools(findJdks(environment, home, system).keys, (nodes + listOfNotNull(current)).toSet())
}

/** 설치된 JDK 의 주 버전과 폴더. 같은 버전이 여럿이면 `JAVA_HOME`, PATH 의 것이 먼저 */
internal fun findJdks(
    environment: Map<String, String> = System.getenv(),
    home: Path = Path.of(System.getProperty("user.home")),
    system: OperatingSystem? = OperatingSystem.detect(),
): Map<Int, Path> {
    val windows = system == OperatingSystem.WINDOWS
    val variables = Variables(environment, windows)
    val jdks = buildList {
        addAll(listOfNotNull(variables["JAVA_HOME"]?.let(::folder)))
        // 링크인 /usr/bin/java 도 실제 위치를 따라간다
        addAll(variables.path.map { it.resolve(executable("javac", windows)) }.filter { it.exists() }.mapNotNull { it.real().parent?.parent })
        addAll(children(home.resolve(".jdks")) + children(home.resolve(".gradle/jdks")) + children(home.resolve(".sdkman/candidates/java")))
        if (windows) {
            val programs = listOfNotNull(variables["ProgramFiles"]?.let(::folder))
            addAll(programs.flatMap { base -> JDK_VENDORS.flatMap { children(base.resolve(it)) } })
        } else if (system == OperatingSystem.MACOS) {
            // Homebrew 의 openjdk 는 Gradle 도 찾지 못하므로 PATH 에 있을 때만 센다
            val folders = listOf(home.resolve("Library/Java/JavaVirtualMachines"), Path.of("/Library/Java/JavaVirtualMachines"))
            addAll(folders.flatMap(::children).map { it.resolve("Contents/Home") })
        } else {
            addAll(children(Path.of("/usr/lib/jvm")))
        }
    }
    return jdks.distinct().asReversed().mapNotNull { folder -> jdkVersion(folder, windows)?.let { it to folder } }.toMap()
}

private class Variables(private val values: Map<String, String>, private val windows: Boolean) {
    /** Windows 의 환경 변수 이름은 대소문자를 구분하지 않는다 */
    operator fun get(name: String) = values.entries.firstOrNull { it.key.equals(name, ignoreCase = windows) }?.value?.takeIf { it.isNotBlank() }

    val path get() = get("PATH").orEmpty().split(File.pathSeparatorChar).mapNotNull(::folder)
}

private val HOMEBREW = listOf("/opt/homebrew/opt", "/usr/local/opt")
private val JDK_VENDORS = listOf("Java", "Eclipse Adoptium", "Microsoft", "Amazon Corretto", "Zulu", "BellSoft")

private fun executable(name: String, windows: Boolean) = if (windows) "$name.exe" else name

/** PATH 에는 비어 있거나 따옴표가 붙은 값도 들어 있다 */
private fun folder(text: String): Path? = try {
    text.trim().trim('"').takeIf { it.isNotEmpty() }?.let(Path::of)
} catch (e: InvalidPathException) {
    null
}

private fun Path.real(): Path = try {
    toRealPath()
} catch (e: IOException) {
    this
}

private fun children(folder: Path): List<Path> = try {
    if (folder.isDirectory()) folder.listDirectoryEntries().filter { it.isDirectory() } else emptyList()
} catch (e: IOException) {
    emptyList()
}

/** [3] JDK 폴더의 주 버전. 실행만 되는 JRE 는 빌드할 수 없으므로 세지 않음 */
private fun jdkVersion(folder: Path, windows: Boolean): Int? = try {
    if (folder.resolve("bin").resolve(executable("javac", windows)).exists()) {
        folder.resolve("release").readLines().firstOrNull { it.startsWith("JAVA_VERSION=") }
            ?.substringAfter('=')?.trim('"')?.let(::major)
    } else {
        null
    }
} catch (e: IOException) {
    null
}

private fun nodeVersion(node: Path): Int? = try {
    runProcess(listOf(node.pathString, "--version"), Duration.ofSeconds(10)).takeIf { it.exitCode == 0 }?.output?.let(::major)
} catch (e: IOException) {
    null
} catch (e: TimeoutException) {
    null
}
