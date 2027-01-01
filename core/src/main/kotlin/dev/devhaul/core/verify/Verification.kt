package dev.devhaul.core.verify

import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.check.GENERATED_FOLDERS
import dev.devhaul.core.process.watchProcess
import dev.devhaul.core.tools.Tool
import dev.devhaul.core.tools.VersionNeed
import dev.devhaul.core.tools.findJdks
import dev.devhaul.core.tools.findRequirements
import java.io.IOException
import java.nio.file.Path
import java.time.Duration
import java.util.jar.JarFile
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.readText

enum class BuildTool { GRADLE, MAVEN }

/** @property folder 빌드 도구의 실행 파일(`gradlew`, `mvnw`)이 있는 폴더 */
data class VerifyTarget(val folder: Path, val tool: BuildTool)

enum class Step { BUILD, TEST, START }

enum class StepState { PASSED, FAILED, TIMED_OUT, SKIPPED }

/**
 * @property command 사용자가 직접 다시 해 볼 명령. 실행하지 않았으면 비어 있음
 * @property message 실패했을 때 빌드 도구나 앱이 남긴 말. 비밀로 보이는 값은 가려져 있음
 */
data class StepResult(
    val step: Step,
    val state: StepState,
    val command: List<String> = emptyList(),
    val causes: List<Cause> = emptyList(),
    val message: List<String> = emptyList(),
)

/** [1] 확인할 수 있는 곳. 프로젝트에 든 `gradlew` 나 `mvnw` 로만 빌드함. 없으면 빈 목록 */
fun findTargets(project: Path): List<VerifyTarget> {
    val found = files(project, depth = 4) { it.name == "gradlew" || it.name == "mvnw" }
        .map { VerifyTarget(it.parent, if (it.name == "gradlew") BuildTool.GRADLE else BuildTool.MAVEN) }
        .filter { it.folder.resolve(wrapper(it.tool)).exists() }
        .distinctBy { it.folder }
        .sortedBy { it.folder }
    return found.filter { target -> found.none { it != target && target.folder.startsWith(it.folder) } }
}

/** [2] 빌드와 시험에 실행할 명령 */
fun buildCommands(target: VerifyTarget): List<Pair<Step, List<String>>> {
    val script = target.folder.resolve(wrapper(target.tool)).pathString
    // 압축을 풀거나 옮기다가 실행 권한이 없어졌을 수 있다
    val start = if (WINDOWS) listOf(script) else listOf("sh", script)
    return when (target.tool) {
        // 데몬을 쓰면 끝난 뒤에도 프로세스가 남는다
        BuildTool.GRADLE -> listOf(
            Step.BUILD to start + listOf("--no-daemon", "--console=plain", "assemble"),
            Step.TEST to start + listOf("--no-daemon", "--console=plain", "--continue", "test"),
        )
        BuildTool.MAVEN -> listOf(
            Step.BUILD to start + listOf("-B", "-DskipTests", "package"),
            Step.TEST to start + listOf("-B", "test"),
        )
    }
}

/**
 * [3] 빌드, 시험, 앱 기동을 차례로 확인
 * - 프로젝트의 코드를 실행하므로 먼저 허락받아야 함
 * - 빌드가 실패하면 멈춤. 시험이 실패해도 기동은 해 봄
 * - [start] 이면 Spring Boot 앱을 켜서 준비됐는지 보고 끔
 */
fun verify(target: VerifyTarget, start: Boolean, startTimeout: Duration = Duration.ofMinutes(3), onStep: (Step) -> Unit = {}): List<StepResult> {
    val jdks = findJdks()
    val environment = javaHome(target, jdks)
    val results = mutableListOf<StepResult>()
    for ((step, command) in buildCommands(target)) {
        if (results.any { it.state != StepState.PASSED }) {
            results += StepResult(step, StepState.SKIPPED)
            continue
        }
        onStep(step)
        val began = System.currentTimeMillis()
        results += run(step, command, target) {
            val result = watchProcess(command, target.folder, BUILD_TIMEOUT, environment)
            val state = when (result.exitCode) {
                0 -> StepState.PASSED
                null -> StepState.TIMED_OUT
                else -> StepState.FAILED
            }
            // 시험이 실패한 까닭은 화면이 아니라 결과 파일에 적힌다
            Outcome(state, result.output, if (step == Step.TEST && state != StepState.PASSED) testReports(target, began) else "")
        }
    }
    if (!start) return results
    if (results.first().state != StepState.PASSED) return results + StepResult(Step.START, StepState.SKIPPED)
    findApps(target).forEach { app ->
        onStep(Step.START)
        results += startApp(app, target, jdks, startTimeout)
    }
    return results
}

/** @property reports 시험 결과 파일의 내용 */
private class Outcome(val state: StepState, val output: String, val reports: String = "")

private fun run(step: Step, command: List<String>, target: VerifyTarget, action: () -> Outcome): StepResult {
    val outcome = try {
        action()
    } catch (e: IOException) {
        Outcome(StepState.FAILED, "")
    }
    val state = outcome.state
    if (state == StepState.PASSED) return StepResult(step, state, command)
    val envFile = if (lacksEnvFile(target.folder)) listOf(Cause(CauseKind.ENV_FILE)) else emptyList()
    val causes = findCauses(outcome.output + outcome.reports)
    // 컴파일 오류는 파일과 줄로 충분하고, 남긴 말에 코드가 섞여 있다
    val message = if (state == StepState.FAILED && causes.none { it.kind == CauseKind.COMPILE }) findMessage(outcome.output, step) else emptyList()
    return StepResult(step, state, command, causes + envFile, message)
}

/** [4] 앱을 켜고 "Started ... in ... seconds" 를 기다린 뒤 끔. 준비되기 전에 정상 종료한 배치 앱도 성공 */
private fun startApp(app: App, target: VerifyTarget, jdks: Map<Int, Path>, timeout: Duration): StepResult {
    val jdk = jdks[app.jdk] ?: jdks.filterKeys { it > app.jdk }.minByOrNull { it.key }?.value
    // 쓰던 포트와 겹치거나 다른 컴퓨터에서 접속되지 않게 한다
    val arguments = listOf("-jar", app.jar.pathString, "--server.port=0", "--server.address=127.0.0.1")
    if (jdk == null) return StepResult(Step.START, StepState.FAILED, listOf("java") + arguments, listOf(Cause(CauseKind.JDK)))
    val command = listOf(jdk.resolve("bin").resolve(if (WINDOWS) "java.exe" else "java").pathString) + arguments
    return run(Step.START, command, target) {
        val result = watchProcess(command, target.folder, timeout, until = STARTED)
        val state = when {
            result.found || result.exitCode == 0 -> StepState.PASSED
            result.exitCode == null -> StepState.TIMED_OUT
            else -> StepState.FAILED
        }
        Outcome(state, result.output)
    }
}

/** @property jdk 빌드할 때 쓴 JDK 의 주 버전 */
private class App(val jar: Path, val jdk: Int)

/** [5] 방금 빌드한 Spring Boot 앱. 폴더마다 가장 새로운 것 */
private fun findApps(target: VerifyTarget): List<App> {
    val output = if (target.tool == BuildTool.GRADLE) "libs" else "target"
    return files(target.folder, depth = 6, all = true) { it.extension == "jar" && it.parent.name == output }
        .mapNotNull(::readApp)
        .groupBy { it.jar.parent }.values
        .map { apps -> apps.maxBy { it.jar.getLastModifiedTime() } }
        .sortedBy { it.jar }
}

private fun readApp(jar: Path): App? = try {
    JarFile(jar.toFile()).use { file ->
        val attributes = file.manifest?.mainAttributes
        if (attributes?.getValue("Start-Class") == null) null else App(jar, attributes.getValue("Build-Jdk-Spec")?.toIntOrNull() ?: 0)
    }
} catch (e: IOException) {
    null
}

/** [6] Java 를 찾을 수 없는 터미널이면 알려 줌. 도구를 방금 설치하면 그럴 수 있음. 있으면 바꾸지 않음 */
private fun javaHome(target: VerifyTarget, jdks: Map<Int, Path>): Map<String, String> {
    if (System.getenv("JAVA_HOME") != null || jdks.isEmpty()) return emptyMap()
    val onPath = System.getenv("PATH").orEmpty().split(java.io.File.pathSeparatorChar).filter { it.isNotBlank() }
        // macOS 의 /usr/bin/java 는 Java 가 없어도 있는 안내용 프로그램이다
        .filterNot { OperatingSystem.detect() == OperatingSystem.MACOS && it == "/usr/bin" }
        .any { java.io.File(it, if (WINDOWS) "java.exe" else "java").exists() }
    if (onPath) return emptyMap()
    val need = findRequirements(target.folder).firstOrNull { it.tool == Tool.JDK }?.version ?: VersionNeed.Unknown
    val major = jdks.keys.filter(need::accepts).minOrNull() ?: jdks.keys.max()
    return mapOf("JAVA_HOME" to jdks.getValue(major).pathString)
}

private fun testReports(target: VerifyTarget, since: Long): String =
    files(target.folder, depth = 8, all = true) { it.extension == "xml" && it.parent.pathString.contains(REPORTS) }
        .filter { it.getLastModifiedTime().toMillis() >= since - 2_000 }
        .take(200)
        .joinToString("\n") { file ->
            try {
                file.readText().take(200_000)
            } catch (e: IOException) {
                ""
            }
        }

/** `.env.example` 같은 본보기는 있는데 `.env` 가 없음 */
private fun lacksEnvFile(folder: Path) = !folder.resolve(".env").exists() &&
    listOf(".env.example", ".env.sample", ".env.template").any { folder.resolve(it).exists() }

private fun files(folder: Path, depth: Int, all: Boolean = false, accept: (Path) -> Boolean): List<Path> =
    folder.toFile().walkTopDown().maxDepth(depth)
        .onEnter { it.name != ".git" && it.name != "node_modules" && it.name != ".gradle" && (all || it.name !in GENERATED_FOLDERS) }
        .map { it.toPath() }.filter { accept(it) && it.isRegularFile() }.toList()

private fun wrapper(tool: BuildTool) = when (tool) {
    BuildTool.GRADLE -> if (WINDOWS) "gradlew.bat" else "gradlew"
    BuildTool.MAVEN -> if (WINDOWS) "mvnw.cmd" else "mvnw"
}

private val WINDOWS = OperatingSystem.detect() == OperatingSystem.WINDOWS
private val BUILD_TIMEOUT = Duration.ofMinutes(30)
private val STARTED = Regex("""Started \S+ in [\d.,]+ seconds""")
private val REPORTS = Regex("""test-results|surefire-reports""")
