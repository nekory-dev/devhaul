package dev.devhaul.core.process

import java.io.IOException
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.TimeUnit

/** @property exitCode 스스로 끝났을 때의 코드. 기다리던 줄이 나왔거나 시간이 지나 종료시켰으면 null */
internal class WatchedResult(val exitCode: Int?, val found: Boolean, val output: String)

/**
 * [1] 오래 걸리는 프로그램을 지켜봄
 * - [until] 에 맞는 줄이 나오거나 [timeout] 이 지나면 자식 프로세스까지 모두 종료시킴
 * - devhaul 이 도중에 꺼져도 함께 종료시킴
 */
internal fun watchProcess(
    command: List<String>,
    folder: Path,
    timeout: Duration,
    environment: Map<String, String> = emptyMap(),
    until: Regex? = null,
): WatchedResult {
    val builder = ProcessBuilder(command).directory(folder.toFile()).redirectErrorStream(true)
    builder.environment().putAll(environment)
    val process = builder.start()
    process.outputStream.close()
    val cleanup = Thread { stopTree(process, Duration.ZERO) }
    Runtime.getRuntime().addShutdownHook(cleanup)
    val output = StringBuilder()
    var found = false
    val lock = Any()
    val reader = Thread.ofPlatform().daemon().name("process-output").start {
        try {
            process.inputStream.bufferedReader().forEachLine { line ->
                synchronized(lock) {
                    output.appendLine(line)
                    if (output.length > MAX_OUTPUT) output.delete(0, output.length - MAX_OUTPUT / 2)
                    if (until != null && until.containsMatchIn(line)) found = true
                }
            }
        } catch (e: IOException) {
            // 종료시키면 읽던 출력이 닫힌다
        }
    }
    try {
        val deadline = System.nanoTime() + timeout.toNanos()
        while (!synchronized(lock) { found } && System.nanoTime() < deadline) {
            if (process.waitFor(100, TimeUnit.MILLISECONDS)) break
        }
        val exitCode = if (process.isAlive) null else process.exitValue()
        if (exitCode == null) stopTree(process, Duration.ofSeconds(10))
        reader.join(Duration.ofSeconds(5))
        return synchronized(lock) { WatchedResult(exitCode, found, output.toString()) }
    } finally {
        stopTree(process, Duration.ZERO)
        Runtime.getRuntime().removeShutdownHook(cleanup)
    }
}

/** [2] 자식까지 종료. 먼저 스스로 정리할 시간을 주고, 남으면 강제로 끝냄 */
private fun stopTree(process: Process, grace: Duration) {
    val all = process.descendants().toList() + process.toHandle()
    if (!grace.isZero) {
        all.forEach { it.destroy() }
        val deadline = System.nanoTime() + grace.toNanos()
        while (all.any { it.isAlive } && System.nanoTime() < deadline) Thread.sleep(50)
    }
    all.filter { it.isAlive }.forEach { it.destroyForcibly() }
}

private const val MAX_OUTPUT = 2_000_000
