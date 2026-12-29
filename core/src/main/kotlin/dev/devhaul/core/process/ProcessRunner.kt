package dev.devhaul.core.process

import java.io.IOException
import java.io.InputStream
import java.time.Duration
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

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
    // 두 출력을 함께 읽는다. 차례로 읽으면 한쪽 버퍼가 찼을 때 멈춘다
    val output = readInBackground(process.inputStream)
    val error = readInBackground(process.errorStream)
    if (timeout != null && !process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
        // 종료시키면 읽던 출력도 닫혀 다른 예외가 날 수 있으므로 결과를 보지 않는다
        process.destroyForcibly()
        throw TimeoutException("${command.first()} did not finish within ${timeout.toSeconds()}s")
    }
    val exitCode = process.waitFor()
    return ProcessResult(exitCode, output.result(), error.result().trim())
}

/** [2] 전용 스레드에서 읽기. 공용 스레드 풀은 코어가 적은 컴퓨터에서 읽기가 다 차지해 다른 일이 멈춘다 */
private fun readInBackground(stream: InputStream): FutureTask<String> {
    val task = FutureTask { stream.bufferedReader().use { it.readText() } }
    Thread.ofPlatform().daemon().name("process-output").start(task)
    return task
}

private fun FutureTask<String>.result(): String = try {
    get()
} catch (e: ExecutionException) {
    throw e.cause ?: e
}
