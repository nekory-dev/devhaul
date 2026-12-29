package dev.devhaul.core.git

import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.io.path.pathString

/** Git 조사 실패. 조사하지 못한 것을 "문제 없음"으로 넘기지 않기 위해 던진다. */
class GitException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** 저장소 하나에서 설치된 git 을 읽기 전용으로 실행한다. */
internal class GitCommand(repository: Path) {
    private val directory = try {
        repository.toRealPath()
    } catch (e: IOException) {
        throw GitException("폴더를 열 수 없다: $repository", e)
    }

    /**
     * [1] 실행 결과를 줄 단위로 반환
     * - 실패하면 [GitException]
     * - [emptyExitCode]: 실패가 아니라 "결과 없음"을 뜻하는 종료 코드
     */
    fun lines(vararg args: String, emptyExitCode: Int = 0): List<String> {
        val result = run(*args)
        if (result.exitCode != 0 && result.exitCode != emptyExitCode) fail(result, args)
        return result.output.lines().filter { it.isNotEmpty() }
    }

    /** [2] `-z` 를 붙인 명령의 결과. 파일 이름의 한글과 줄바꿈을 그대로 얻는다 */
    fun records(vararg args: String): List<String> {
        val result = run(*args)
        if (result.exitCode != 0) fail(result, args)
        return result.output.split('\u0000').filter { it.isNotEmpty() }
    }

    /**
     * [3] 예, 아니요로 답하는 명령
     * - 종료 코드 0 과 1 이 답이고, 나머지는 실패
     */
    fun succeeds(vararg args: String): Boolean {
        val result = run(*args)
        return when (result.exitCode) {
            0 -> true
            1 -> false
            else -> fail(result, args)
        }
    }

    private fun run(vararg args: String): Result {
        val process = try {
            ProcessBuilder(COMMAND + args).directory(directory.toFile()).apply { isolate(environment()) }.start()
        } catch (e: IOException) {
            throw GitException("git 을 실행할 수 없다. 설치와 PATH 를 확인한다", e)
        }
        process.outputStream.close()
        // 두 출력을 함께 읽는다. 차례로 읽으면 한쪽 버퍼가 찼을 때 멈춘다
        val error = CompletableFuture.supplyAsync { process.errorStream.bufferedReader().readText() }
        val output = process.inputStream.bufferedReader().readText()
        return Result(process.waitFor(), output, error.join().trim())
    }

    /**
     * [4] 실행 환경 분리
     * - 다른 저장소를 가리키는 변수 제거 (Git 훅 안에서 실행한 경우)
     * - 상위 폴더의 저장소를 찾아 올라가지 않음
     * - 잠금 파일 생성, 누락 객체 내려받기 금지
     */
    private fun isolate(environment: MutableMap<String, String>) {
        environment -= REPOSITORY_VARIABLES
        directory.parent?.let { environment["GIT_CEILING_DIRECTORIES"] = it.pathString }
        environment["GIT_OPTIONAL_LOCKS"] = "0"
        environment["GIT_NO_LAZY_FETCH"] = "1"
    }

    private fun fail(result: Result, args: Array<out String>): Nothing =
        throw GitException("git ${args.first()} 실패 (종료 코드 ${result.exitCode}, $directory): ${result.error}")

    private class Result(val exitCode: Int, val output: String, val error: String)

    private companion object {
        // fsmonitor 는 저장소에 적힌 프로그램이나 상주 프로세스를 실행하므로 끈다
        val COMMAND = listOf("git", "-c", "core.fsmonitor=false")

        val REPOSITORY_VARIABLES = setOf(
            "GIT_DIR",
            "GIT_WORK_TREE",
            "GIT_COMMON_DIR",
            "GIT_INDEX_FILE",
            "GIT_OBJECT_DIRECTORY",
            "GIT_ALTERNATE_OBJECT_DIRECTORIES",
            "GIT_NAMESPACE",
        )
    }
}
