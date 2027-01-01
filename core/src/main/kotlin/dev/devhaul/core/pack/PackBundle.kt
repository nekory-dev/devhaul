package dev.devhaul.core.pack

import kage.Age
import kage.crypto.scrypt.ScryptRecipient
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createFile
import kotlin.io.path.deleteIfExists
import kotlin.io.path.fileSize
import kotlin.io.path.inputStream
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.moveTo
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.readAttributes
import kotlin.io.path.readSymbolicLink
import kotlin.io.path.relativeTo

/** 묶는 동안 [path] 가 사라지거나 바뀜. 앞뒤가 섞인 내용을 옮기지 않으려고 멈춘다 */
class SourceChangedException(val path: Path) : Exception("changed while packing: $path")

/** 묶음을 묶을 폴더 안에 만들려고 함 */
class DestinationInsideException(val project: Path) : Exception("destination is inside $project")

/**
 * @property files 묶은 파일 수
 * @property bytes 묶기 전의 크기
 * @property unreadable 계획할 때는 있었지만 열 수 없어 빠진 파일
 * @property receipt 이 묶음을 연 쪽만 만들 수 있는 값
 */
class PackResult(val bundle: Path, val files: Int, val bytes: Long, val bundleSize: Long, val unreadable: List<Path>, val receipt: String)

/**
 * [1] 암호화한 묶음 만들기
 * - 다 만들고 다시 읽어 확인할 때까지 [bundle] 이라는 이름을 주지 않음. 실패하면 만들다 만 파일을 지움
 * - [bundle] 이 이미 있으면 덮어쓰지 않고 실패
 * - [secrets]: 사용자가 고른 비밀 파일. 계획에 없는 파일은 넣을 수 없음
 */
fun packBundle(
    plan: PackPlan,
    secrets: Set<Path>,
    bundle: Path,
    password: String,
    onProject: (Path) -> Unit = {},
    onVerify: () -> Unit = {},
): PackResult = packBundle(plan, secrets, bundle, password, ScryptRecipient.DEFAULT_WORK_FACTOR, onProject, onVerify)

/** @param workFactor 비밀번호 계산의 무게. 기본값은 계산마다 메모리 256MB 를 써서 시험에서만 줄인다 */
internal fun packBundle(
    plan: PackPlan,
    secrets: Set<Path>,
    bundle: Path,
    password: String,
    workFactor: Int,
    onProject: (Path) -> Unit = {},
    onVerify: () -> Unit = {},
): PackResult {
    require(plan.secrets.map { it.path }.containsAll(secrets)) { "unknown secret file" }
    val folder = bundle.toAbsolutePath().parent.toRealPath()
    plan.projects.firstOrNull { folder.startsWith(it) }?.let { throw DestinationInsideException(it) }

    val part = folder.resolve("${bundle.name}.part").createFile()
    try {
        val writer = BundleWriter(plan, secrets, onProject)
        val manifest = writer.write(part, ScryptRecipient(passwordBytes(password), workFactor))
        onVerify()
        if (verifyBundle(part, password) != manifest) throw DamagedBundleException()
        part.moveTo(folder.resolve(bundle.name))
        return PackResult(bundle, manifest.files.size, manifest.files.sumOf { it.size }, bundle.fileSize(), writer.unreadable, receipt(manifest))
    } finally {
        part.deleteIfExists()
    }
}

private class BundleWriter(private val plan: PackPlan, private val secrets: Set<Path>, private val onProject: (Path) -> Unit) {
    val unreadable = mutableListOf<Path>()
    private val buffer = ByteArray(BUFFER_SIZE)

    fun write(part: Path, recipient: ScryptRecipient): Manifest {
        val encrypted = Age.encryptStream(listOf(recipient), SyncedOutput(part).buffered(BUFFER_SIZE))
        return ZipOutputStream(encrypted.buffered(BUFFER_SIZE)).use { zip ->
            // 용량 대부분이 이미 압축된 Git 객체라 빠른 쪽을 고른다
            zip.setLevel(Deflater.BEST_SPEED)
            val files = writeFiles(zip)
            plan.emptyFolders.forEach {
                zip.putNextEntry(ZipEntry("$FILES${composedName(it)}/"))
                zip.closeEntry()
            }
            val manifest = manifest(files)
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(encode(manifest))
            zip.closeEntry()
            manifest
        }
    }

    private fun writeFiles(zip: ZipOutputStream): List<FileEntry> {
        val byProject = (plan.files + secrets.sorted().map { PackFile(it, 0, stored = composed(it, plan.system)) }).groupBy { file -> plan.projects.first { file.path.startsWith(it) } }
        return plan.projects.flatMap { project ->
            onProject(project)
            byProject[project].orEmpty().mapNotNull { writeFile(zip, it.path, name(it.stored), it.executable) }
        }
    }

    /**
     * [1] 파일 하나 쓰기
     * - 열 수 없거나 다른 프로그램이 잠근 파일은 건너뛰고 기록
     * - 읽는 동안 사라지거나 바뀌면 [SourceChangedException]
     */
    private fun writeFile(zip: ZipOutputStream, file: Path, name: String, gitExecutable: Boolean?): FileEntry? {
        val before = attributes(file)
        val input = try {
            file.inputStream()
        } catch (e: NoSuchFileException) {
            throw SourceChangedException(file)
        } catch (e: IOException) {
            unreadable.add(file)
            return null
        }
        input.use {
            // 잠긴 파일은 열 때가 아니라 읽을 때 실패한다. zip 에 이름을 쓰기 전에 확인한다
            var read = try {
                input.read(buffer)
            } catch (e: IOException) {
                unreadable.add(file)
                return null
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            zip.putNextEntry(ZipEntry(FILES + name).apply { lastModifiedTime = before.lastModifiedTime() })
            while (read != -1) {
                digest.update(buffer, 0, read)
                zip.write(buffer, 0, read)
                size += read
                read = readMore(input, file)
            }
            zip.closeEntry()
            val after = attributes(file)
            if (size != after.size() || before.lastModifiedTime() != after.lastModifiedTime()) throw SourceChangedException(file)
            return FileEntry(name, size, digest.digest().toHex(), before.lastModifiedTime().toMillis(), isExecutable(file) ?: gitExecutable)
        }
    }

    private fun readMore(input: InputStream, file: Path) = try {
        input.read(buffer)
    } catch (e: IOException) {
        throw SourceChangedException(file)
    }

    private fun attributes(file: Path): BasicFileAttributes = try {
        file.readAttributes<BasicFileAttributes>()
    } catch (e: IOException) {
        throw SourceChangedException(file)
    }

    private fun isExecutable(file: Path): Boolean? =
        Files.getFileAttributeView(file, PosixFileAttributeView::class.java)
            ?.readAttributes()?.permissions()?.contains(PosixFilePermission.OWNER_EXECUTE)

    private fun manifest(files: List<FileEntry>): Manifest {
        val single = plan.extras.filter { it.isRegularFile() }.toSet()
        // 읽지 못한 낱개 파일을 적으면 풀 때 같은 이름의 폴더가 생긴다
        val written = files.mapTo(HashSet()) { it.path }
        val packed = plan.projects.filter { it !in single || composedName(it) in written }
        return manifest(files, packed, if (single.isEmpty()) FOLDERS_ONLY_VERSION else FORMAT_VERSION)
    }

    private fun manifest(files: List<FileEntry>, projects: List<Path>, version: Int) = Manifest(
        formatVersion = version,
        os = plan.system?.name?.lowercase(),
        projects = projects.map(::composedName),
        extras = projects.filter { it in plan.extras }.map(::composedName),
        files = files,
        emptyFolders = plan.emptyFolders.map(::composedName),
        links = plan.links.map { LinkEntry(composedName(it), it.readSymbolicLink().pathString) },
        notes = (
            plan.notes + plan.secrets.filter { it.path !in secrets }.map { PackNote(it.path, NoteKind.SECRET) } +
                unreadable.map { PackNote(it, NoteKind.UNREADABLE) }
            ).map { NoteEntry(composedName(it.path), it.kind.name.lowercase()) },
    )

    private fun composedName(path: Path) = name(composed(path, plan.system))

    /** 묶음 안의 경로. 이미 묶음에 적을 이름으로 바꾼 위치를 받는다 */
    private fun name(stored: Path) = stored.relativeTo(composed(plan.base, plan.system)).invariantSeparatorsPathString
}

/** 닫기 전에 디스크까지 쓴다. USB 를 바로 뽑아도 되게 하려는 것이다 */
private class SyncedOutput(path: Path) : OutputStream() {
    private val file = FileOutputStream(path.toFile())

    override fun write(b: Int) = file.write(b)

    override fun write(b: ByteArray, off: Int, len: Int) = file.write(b, off, len)

    override fun close() = file.use { it.fd.sync() }
}
