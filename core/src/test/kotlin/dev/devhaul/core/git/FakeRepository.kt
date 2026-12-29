package dev.devhaul.core.git

import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.exists
import kotlin.io.path.pathString

/**
 * 시험용 가짜 저장소. 임시 폴더 안에서만 만든다.
 * - 시험을 돌리는 사람의 Git 설정(서명, 훅, 기본 브랜치)은 읽지 않는다
 */
class FakeRepository private constructor(private val root: Path, val path: Path) {
    /** [1] 커밋 추가 */
    fun commit(message: String) = apply { git("commit", "--quiet", "--allow-empty", "-m", message) }

    /** [2] 빈 원격 저장소를 만들어 연결 */
    fun addRemote(name: String = "origin") = apply {
        val remote = root.resolve("$name.git")
        runGit(root, root, "init", "--quiet", "--bare", remote.pathString)
        git("remote", "add", name, remote.pathString)
    }

    /** [3] 저장소 안에서 Git 명령 실행 */
    fun git(vararg args: String) = runGit(root, path, *args)

    companion object {
        fun create(root: Path, name: String = "shop-api"): FakeRepository {
            val path = root.resolve(name).createDirectories()
            return FakeRepository(root, path).apply { git("init", "--quiet", "--initial-branch=main") }
        }

        private fun runGit(root: Path, directory: Path, vararg args: String) {
            val config = root.resolve("empty.gitconfig").apply { if (!exists()) createFile() }
            val process = ProcessBuilder("git", *args)
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .apply {
                    environment().keys.removeIf { it.startsWith("GIT_") }
                    environment() += mapOf(
                        "GIT_CONFIG_GLOBAL" to config.pathString,
                        "GIT_CONFIG_NOSYSTEM" to "1",
                        "GIT_AUTHOR_NAME" to "tester",
                        "GIT_AUTHOR_EMAIL" to "tester@example.com",
                        "GIT_COMMITTER_NAME" to "tester",
                        "GIT_COMMITTER_EMAIL" to "tester@example.com",
                    )
                }
                .start()
            val output = process.inputStream.bufferedReader().readText()
            check(process.waitFor() == 0) { "git ${args.joinToString(" ")} 실패: $output" }
        }
    }
}
