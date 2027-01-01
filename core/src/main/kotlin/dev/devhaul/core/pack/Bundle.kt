package dev.devhaul.core.pack

import kage.Age
import kage.crypto.scrypt.ScryptIdentity
import kage.errors.CryptoException
import kage.errors.ParseException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.file.Path
import java.security.MessageDigest
import java.text.Normalizer
import java.util.HexFormat
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.zip.ZipInputStream
import kotlin.io.path.inputStream

/*
 * 묶음 파일의 형식: age(비밀번호) 안에 zip.
 * - devhaul 이 없어도 age 와 압축 프로그램으로 열 수 있다
 * - `files/` 아래에 파일이 있고, 맨 끝의 `manifest.json` 에 해시가 있다
 */

internal const val FILES = "files/"
internal const val MANIFEST = "manifest.json"

/** 읽을 수 있는 가장 새 형식. 2 는 프로젝트가 아닌 낱개 파일이 든 묶음이고, 예전 버전은 복원하지 못함 */
internal const val FORMAT_VERSION = 2
internal const val FOLDERS_ONLY_VERSION = 1
internal const val BUFFER_SIZE = 1 shl 16

/**
 * 묶음의 내용. 경로는 기준 폴더부터이고 구분자는 `/`
 *
 * @property extras [projects] 에 든 것 중 프로젝트가 아닌 파일과 폴더
 */
@Serializable
internal data class Manifest(
    val formatVersion: Int,
    val os: String?,
    val projects: List<String> = emptyList(),
    val files: List<FileEntry>,
    val emptyFolders: List<String>,
    val links: List<LinkEntry>,
    val notes: List<NoteEntry>,
    val extras: List<String> = emptyList(),
)

/** @property executable 실행 권한. Windows 처럼 알 수 없으면 null */
@Serializable
internal data class FileEntry(val path: String, val size: Long, val sha256: String, val modified: Long, val executable: Boolean?)

@Serializable
internal data class LinkEntry(val path: String, val target: String)

@Serializable
internal data class NoteEntry(val path: String, val kind: String)

/** 묶음을 열 수 없음. 비밀번호가 틀린 것과 암호 정보가 손상된 것은 구분할 수 없다 */
class WrongPasswordException(cause: Throwable) : Exception("wrong password or damaged header", cause)

/** 이 버전이 모르는 새 형식의 묶음 */
class NewerBundleException : Exception("bundle was made by a newer version")

/** 묶음의 내용이 손상됨 */
class DamagedBundleException(cause: Throwable? = null) : Exception("damaged bundle", cause)

/** [1] 비밀번호를 바이트로. 같은 글자도 운영체제마다 다르게 저장될 수 있어 한 형태로 맞춤 */
internal fun passwordBytes(password: String) = Normalizer.normalize(password, Normalizer.Form.NFC).toByteArray()

internal fun ByteArray.toHex(): String = HexFormat.of().formatHex(this)

internal fun encode(manifest: Manifest) = Json.encodeToString(Manifest.serializer(), manifest).toByteArray()

/** 파일의 해시를 모두 알아야 만들 수 있는 값. 묶음을 열었다는 증거로 쓴다 */
internal fun receipt(manifest: Manifest): String {
    val digest = MessageDigest.getInstance("SHA-256")
    manifest.files.forEach { digest.update("${it.path}\n${it.size}\n${it.sha256}\n".toByteArray()) }
    return digest.digest().toHex()
}

private val json = Json { ignoreUnknownKeys = true }

@Serializable
private data class ManifestVersion(val formatVersion: Int)

private fun decode(text: String): Manifest {
    if (json.decodeFromString(ManifestVersion.serializer(), text).formatVersion > FORMAT_VERSION) throw NewerBundleException()
    return json.decodeFromString(Manifest.serializer(), text)
}

/**
 * [2] 묶음 전체를 읽어 해시까지 확인하고 내용을 반환
 * - 비밀번호가 틀리면 [WrongPasswordException], 하나라도 다르면 [DamagedBundleException]
 * - [open]: 파일 내용을 받을 곳. 기본은 버리므로 디스크에 아무것도 쓰지 않음.
 *   끝까지 성공하기 전에 받은 내용은 믿으면 안 됨
 */
internal fun verifyBundle(bundle: Path, password: String, open: (String) -> OutputStream? = { null }): Manifest = decrypt(bundle, password) { input ->
    val actual = HashMap<String, Pair<Long, String>>()
    var manifest: Manifest? = null
    val zip = ZipInputStream(input)
    while (true) {
        val entry = zip.nextEntry ?: break
        when {
            entry.name == MANIFEST -> manifest = decode(zip.readBytes().decodeToString())
            entry.isDirectory -> Unit
            else -> {
                val digest = MessageDigest.getInstance("SHA-256")
                if (!entry.name.startsWith(FILES)) throw DamagedBundleException()
                val output = open(entry.name.removePrefix(FILES)) ?: OutputStream.nullOutputStream()
                val size = output.use { zip.copyTo(DigestSink(digest, it), BUFFER_SIZE) }
                if (actual.put(entry.name, size to digest.digest().toHex()) != null) throw DamagedBundleException()
            }
        }
    }
    val result = manifest ?: throw DamagedBundleException()
    if (result.files.associate { FILES + it.path to (it.size to it.sha256) } != actual) throw DamagedBundleException()
    result
}

/**
 * [3] 암호를 풀며 읽기
 * - 뒷부분이 손상돼도 앞부분은 먼저 나옴. [read] 는 끝까지 성공하기 전에 결과를 쓰면 안 됨
 */
private fun <T> decrypt(bundle: Path, password: String, read: (InputStream) -> T): T {
    val input = PipedInputStream(BUFFER_SIZE * 4)
    val output = PipedOutputStream(input)
    val decryption = FutureTask {
        output.use { Age.decryptStream(listOf(ScryptIdentity(passwordBytes(password))), bundle.inputStream(), it) }
    }
    // 공용 스레드 풀은 다른 일이 차지하면 시작하지 못할 수 있어 전용 스레드를 쓴다
    Thread.ofPlatform().daemon().name("bundle-decrypt").start(decryption)
    val result = runCatching {
        // zip 이 끝난 뒤까지 읽어야 묶음이 잘리지 않은 것을 확인할 수 있다
        input.use { source -> read(source).also { source.copyTo(OutputStream.nullOutputStream()) } }
    }
    try {
        decryption.get()
    } catch (e: ExecutionException) {
        when (val cause = e.cause) {
            is CryptoException -> throw if (isPasswordError(cause)) WrongPasswordException(cause) else DamagedBundleException(cause)
            is ParseException -> throw DamagedBundleException(cause)
            // 읽는 쪽이 먼저 멈춰서 난 오류이면 그쪽 오류를 알린다
            else -> if (result.isSuccess) throw cause ?: e
        }
    }
    return result.getOrElse { error ->
        throw when (error) {
            is IOException, is SerializationException, is IllegalArgumentException -> DamagedBundleException(error)
            else -> error
        }
    }
}

private fun isPasswordError(error: CryptoException) =
    error is kage.errors.InvalidIdentityException || error is kage.errors.NoIdentitiesException ||
        error is kage.errors.IncorrectIdentityException

private class DigestSink(private val digest: MessageDigest, private val output: OutputStream) : OutputStream() {
    override fun write(b: Int) = write(byteArrayOf(b.toByte()))

    override fun write(b: ByteArray, off: Int, len: Int) {
        digest.update(b, off, len)
        output.write(b, off, len)
    }
}
