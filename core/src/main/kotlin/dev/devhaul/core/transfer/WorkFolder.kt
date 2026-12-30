package dev.devhaul.core.transfer

import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.fileStore
import kotlin.io.path.isDirectory

/**
 * 보내거나 받는 동안만 쓰는 폴더. 다른 사용자는 읽을 수 없다.
 * - Ctrl+C 로 끝내도 지운다. 보내기를 멈추는 보통의 방법이기 때문이다
 */
class WorkFolder private constructor(val path: Path) : AutoCloseable {
    private val cleanup = Thread(::delete)

    init {
        Runtime.getRuntime().addShutdownHook(cleanup)
    }

    override fun close() {
        delete()
        try {
            Runtime.getRuntime().removeShutdownHook(cleanup)
        } catch (_: IllegalStateException) {
            // 이미 끝나는 중이라 등록한 정리가 실행된다
        }
    }

    @OptIn(ExperimentalPathApi::class)
    private fun delete() {
        try {
            path.deleteRecursively()
        } catch (_: IOException) {
            // 암호화한 묶음만 들어 있어 남아도 읽을 수 없다
        }
    }

    companion object {
        /** [1] [bytes] 가 들어갈 곳에 만듦. 임시 폴더가 메모리에 있는 Linux 는 작을 수 있어 홈 폴더도 봄. 없으면 null */
        fun create(bytes: Long): WorkFolder? = listOf("java.io.tmpdir", "user.home").map { Path.of(System.getProperty(it)) }
            .firstOrNull { it.isDirectory() && it.fileStore().usableSpace > bytes }
            ?.let { WorkFolder(createTempDirectory(it, "devhaul-")) }
    }
}
