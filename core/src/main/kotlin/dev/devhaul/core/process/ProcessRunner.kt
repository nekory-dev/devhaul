package dev.devhaul.core.process

import java.io.IOException
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

internal class ProcessResult(val exitCode: Int, val output: String, val error: String = "")

/**
 * [1] 외부 프로그램을 실행하고 끝날 때까지 기다림
 * - 프로그램이 없으면 [IOException]
 * - [timeout] 안에 끝나지 않으면 종료시키고 [TimeoutException]
 */
internal fun runProcess(
    command: List<String>,
    timeout: Duration? = null,
    configure: ProcessBuilder.() -> Unit = {},
): ProcessResult {
    val process = ProcessBuilder(command).apply(configure).start()
    process.outputStream.close()
    val timedOut = AtomicBoolean()
    val watchdog = timeout?.let {
        val delay = CompletableFuture.delayedExecutor(it.toMillis(), TimeUnit.MILLISECONDS)
        CompletableFuture.runAsync({ timedOut.set(true); process.destroyForcibly() }, delay)
    }
    try {
        // 두 출력을 함께 읽는다. 차례로 읽으면 한쪽 버퍼가 찼을 때 멈춘다
        val error = CompletableFuture.supplyAsync { process.errorStream.bufferedReader().readText() }
        val output = process.inputStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        val errorText = error.join().trim()
        if (timedOut.get()) throw timeoutOf(command, timeout)
        return ProcessResult(exitCode, output, errorText)
    } catch (e: IOException) {
        // Linux 에서는 종료시킬 때 읽던 출력도 닫혀 다른 예외가 난다. 프로그램이 없는 것과 구분한다
        throw if (timedOut.get()) timeoutOf(command, timeout) else e
    } catch (e: CompletionException) {
        throw if (timedOut.get()) timeoutOf(command, timeout) else e
    } finally {
        watchdog?.cancel(false)
    }
}

private fun timeoutOf(command: List<String>, timeout: Duration?) =
    TimeoutException("${command.first()} did not finish within ${timeout?.toSeconds()}s")
