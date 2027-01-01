package dev.devhaul.core.pack

import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.git.GitException
import dev.devhaul.core.git.adjustConfig
import dev.devhaul.core.git.restoreLineEndings
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.createDirectory
import kotlin.io.path.createParentDirectories
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.fileStore
import kotlin.io.path.inputStream
import kotlin.io.path.moveTo
import kotlin.io.path.name
import kotlin.io.path.outputStream
import kotlin.io.path.setLastModifiedTime

/** 파일을 쓰지 못함. 만들던 프로젝트는 모두 지웠다 */
class RestoreFailedException(cause: IOException) : Exception(cause.message, cause)

/** 남은 용량 부족. 아무것도 쓰지 않았다 */
class NotEnoughSpaceException(val needed: Long, val available: Long) : Exception("needs $needed bytes, $available available")

/** 묶음에 든 것을 새 컴퓨터에 그대로 만들 수 없는 이유 */
enum class RestoreProblemKind {
    /** 같은 이름의 폴더나 파일이 이미 있는 프로젝트 */
    EXISTS,

    /** 지난번에 풀다가 중단되어 남은 폴더가 있는 프로젝트 */
    LEFTOVER,

    /** Windows 에서 쓸 수 없는 이름 */
    NAME,

    /** 대소문자를 구분하지 않으면 다른 파일과 이름이 같음 */
    CASE,

    /** 만들 수 없는 링크 */
    LINK,

    /** Git 설정이나 줄바꿈을 맞추지 못한 저장소. 파일은 복원했다 */
    GIT_SETTINGS,
}

data class RestoreProblem(val path: String, val kind: RestoreProblemKind)

/** @property extra 프로젝트가 아니지만 사용자가 골라 묶은 파일이나 폴더인지 */
data class BundledProject(val name: String, val files: Int, val bytes: Long, val extra: Boolean = false)

/** 끝까지 검증한 묶음. */
class BundleContents internal constructor(internal val bundle: Path, internal val password: String, internal val manifest: Manifest) {
    val projects: List<BundledProject> = projectNames(manifest).map { name ->
        val files = manifest.files.filter { isInside(it.path, name) }
        BundledProject(name, files.size, files.sumOf { it.size }, name in manifest.extras)
    }

    /** 이 묶음을 연 쪽만 만들 수 있는 값. 다 받았다고 알릴 때 쓴다 */
    val receipt: String get() = receipt(manifest)

    /** 묶을 때 빠졌거나 살펴봐야 하는 것. 다시 만들 수 있어 뺀 것은 제외 */
    val notes: List<Pair<String, NoteKind>> = manifest.notes.mapNotNull { note ->
        NoteKind.entries.find { it.name.equals(note.kind, ignoreCase = true) }?.let { note.path to it }
    }.filter { it.second != NoteKind.REGENERATED }
}

/**
 * 복원 계획.
 *
 * @property projects 새로 만드는 프로젝트
 * @property problems 만들지 않는 프로젝트와 파일
 */
class RestorePlan internal constructor(
    internal val contents: BundleContents,
    val target: Path,
    val projects: List<BundledProject>,
    val problems: List<RestoreProblem>,
    internal val files: Map<String, FileEntry>,
    internal val system: OperatingSystem?,
)

/** @property lineEndings 줄바꿈을 되돌린 파일 수 */
class RestoreResult(val files: Int, val lineEndings: Int, val problems: List<RestoreProblem>)

/** [1] 묶음 전체를 검증하고 내용 반환. 디스크에 아무것도 쓰지 않음 */
fun openBundle(bundle: Path, password: String): BundleContents {
    val manifest = verifyBundle(bundle, password)
    val paths = manifest.files.map { it.path } + manifest.emptyFolders + manifest.links.map { it.path }
    val projects = projectNames(manifest)
    // pack 은 이런 묶음을 만들지 않는다. 대상 폴더 밖에 쓰지 못하게 막는다
    if ((paths + projects).any { !isSafe(it) } || paths.any { path -> projects.none { isInside(path, it) } }) throw DamagedBundleException()
    return BundleContents(bundle, password, manifest)
}

/**
 * [2] 복원 계획. 대상 폴더를 읽기만 함
 * - 이미 있는 프로젝트는 통째로 건너뜀. 두 저장소의 파일이 섞이면 둘 다 망가질 수 있음
 */
fun planRestore(contents: BundleContents, target: Path, system: OperatingSystem? = OperatingSystem.detect()): RestorePlan {
    val problems = mutableListOf<RestoreProblem>()
    val caseSensitive = system == OperatingSystem.LINUX
    // macOS 는 합친 글자와 자모로 풀린 글자도 같은 이름으로 본다
    fun same(path: String) = (if (system == OperatingSystem.MACOS) composed(path) else path).lowercase()
    val used = HashSet<String>()
    val projects = contents.projects.filter { project ->
        val kind = when {
            system == OperatingSystem.WINDOWS && !isWindowsName(project.name) -> RestoreProblemKind.NAME
            resolve(target, project.name).exists(LinkOption.NOFOLLOW_LINKS) -> RestoreProblemKind.EXISTS
            staging(target, project.name).exists(LinkOption.NOFOLLOW_LINKS) -> RestoreProblemKind.LEFTOVER
            !caseSensitive && !used.add(same(project.name)) -> RestoreProblemKind.CASE
            else -> null
        }
        if (kind != null) problems.add(RestoreProblem(project.name, kind))
        kind == null
    }

    val entries = contents.manifest.files.filter { file -> projects.any { isInside(file.path, it.name) } }
    val folders = if (caseSensitive) emptySet() else entries.flatMapTo(HashSet()) { parents(same(it.path)) }
    val names = HashSet<String>()
    val files = entries.filter { file ->
        val key = same(file.path)
        val kind = when {
            system == OperatingSystem.WINDOWS && !isWindowsName(file.path) -> RestoreProblemKind.NAME
            !caseSensitive && (key in folders || !names.add(key)) -> RestoreProblemKind.CASE
            else -> null
        }
        if (kind != null) problems.add(RestoreProblem(file.path, kind))
        kind == null
    }
    // 만들 수 없는 낱개 파일을 남기면 같은 이름의 폴더가 생긴다
    val excluded = (entries - files.toSet()).mapTo(HashSet()) { it.path }
    return RestorePlan(contents, target, projects.filter { it.name !in excluded }, problems, files.associateBy { it.path }, system)
}

/**
 * [3] 계획대로 복원
 * - 프로젝트마다 임시 이름의 폴더에 만들고, 묶음을 끝까지 다시 확인한 뒤에 제 이름을 줌
 * - 실패하면 임시 폴더를 지움. 이미 있는 파일은 덮어쓰지도 지우지도 않음
 */
fun restore(plan: RestorePlan, onAdjust: () -> Unit = {}): RestoreResult = try {
    Restorer(plan, onAdjust).run()
} catch (e: IOException) {
    throw RestoreFailedException(e)
}

private class Restorer(private val plan: RestorePlan, private val onAdjust: () -> Unit) {
    private val manifest = plan.contents.manifest
    private val windows = plan.system == OperatingSystem.WINDOWS
    private val problems = mutableListOf<RestoreProblem>()
    private val created = mutableListOf<Path>()

    @OptIn(ExperimentalPathApi::class)
    fun run(): RestoreResult {
        plan.target.createDirectories()
        val needed = plan.files.values.sumOf { it.size }
        val available = plan.target.fileStore().usableSpace
        if (needed > available) throw NotEnoughSpaceException(needed, available)
        try {
            plan.projects.forEach {
                val folder = staging(plan.target, it.name).createParentDirectories()
                when {
                    it.name !in plan.files -> created.add(folder.createDirectory())
                    folder.exists(LinkOption.NOFOLLOW_LINKS) -> throw FileAlreadyExistsException(folder.toString())
                    else -> created.add(folder) // 낱개 파일은 내용을 쓸 때 만든다
                }
            }
            writeFiles()
            manifest.emptyFolders.filter(::isPlanned).forEach { createFolder(it) }
            val lineEndings = if (movedBetweenWindowsAndOthers()) adjustRepositories() else 0
            manifest.links.filter { isPlanned(it.path) }.forEach(::createLink)
            plan.projects.forEach { rename(staging(plan.target, it.name), resolve(plan.target, it.name)) }
            return RestoreResult(plan.files.size, lineEndings, problems)
        } finally {
            created.filter { it.exists(LinkOption.NOFOLLOW_LINKS) }.forEach { it.deleteRecursively() }
        }
    }

    private fun projectOf(path: String) = plan.projects.firstOrNull { isInside(path, it.name) }?.name

    private fun isPlanned(path: String) = projectOf(path) != null

    /** 임시 폴더 안의 위치 */
    private fun locate(path: String): Path {
        val project = checkNotNull(projectOf(path))
        return resolve(staging(plan.target, project), path.removePrefix(project).removePrefix("/"))
    }

    private fun writeFiles() {
        val again = try {
            verifyBundle(plan.contents.bundle, plan.contents.password) { path ->
                if (path in plan.files) FileOutput(locate(path)) else null
            }
        } catch (e: WriteException) {
            throw e.error
        }
        // 미리보기 뒤에 묶음 파일이 바뀌었다
        if (again != manifest) throw DamagedBundleException()
        plan.files.values.forEach { entry ->
            val file = locate(entry.path)
            setExecutable(file, entry.executable)
            file.setLastModifiedTime(FileTime.fromMillis(entry.modified))
        }
    }

    /** 실행 권한을 모르면 `#!` 로 시작하는 스크립트에 준다. Windows 에서 온 `gradlew` 가 여기에 해당 */
    private fun setExecutable(file: Path, executable: Boolean?) {
        val view = Files.getFileAttributeView(file, PosixFileAttributeView::class.java) ?: return
        if (!(executable ?: file.inputStream().use { it.readNBytes(2).decodeToString() == "#!" })) return
        val permissions = view.readAttributes().permissions()
        val added = permissions.mapNotNull {
            when (it) {
                PosixFilePermission.OWNER_READ -> PosixFilePermission.OWNER_EXECUTE
                PosixFilePermission.GROUP_READ -> PosixFilePermission.GROUP_EXECUTE
                PosixFilePermission.OTHERS_READ -> PosixFilePermission.OTHERS_EXECUTE
                else -> null
            }
        }
        view.setPermissions(permissions + added)
    }

    private fun createFolder(path: String) {
        if (windows && !isWindowsName(path)) problems.add(RestoreProblem(path, RestoreProblemKind.NAME)) else locate(path).createDirectories()
    }

    /** 프로젝트 안을 가리키는 상대 경로만 만든다. 옛 컴퓨터의 위치를 가리키는 링크는 새 컴퓨터에서 맞지 않다 */
    private fun createLink(link: LinkEntry) {
        val target = if (manifest.os == "windows") link.target.replace('\\', '/') else link.target
        val restored = try {
            val file = locate(link.path)
            val destination = Path.of(target)
            val root = staging(plan.target, checkNotNull(projectOf(link.path)))
            val inside = !target.startsWith("/") && !destination.isAbsolute && file.resolveSibling(destination).normalize().startsWith(root)
            if (inside) file.createParentDirectories().createSymbolicLinkPointingTo(destination)
            inside
        } catch (e: IOException) {
            false // Windows 에서는 관리자 권한이나 개발자 모드가 있어야 만들 수 있다
        } catch (e: InvalidPathException) {
            false
        }
        if (!restored) problems.add(RestoreProblem(link.path, RestoreProblemKind.LINK))
    }

    private fun movedBetweenWindowsAndOthers() = manifest.os != null && (manifest.os == "windows") != windows

    /** 저장소의 설정과 줄바꿈을 이 운영체제에 맞춘다. 실패해도 파일은 온전하므로 알리고 계속한다 */
    private fun adjustRepositories(): Int {
        val detached = manifest.notes.filter { it.kind.equals(NoteKind.GIT_ELSEWHERE.name, ignoreCase = true) }.map { it.path }
        val repositories = plan.files.keys.mapNotNull { REPOSITORY.matchEntire(it)?.groupValues?.get(1) }.filter { it !in detached }.sorted()
        if (repositories.isEmpty()) return 0
        onAdjust()
        return repositories.sumOf { repository ->
            try {
                val folder = locate(repository)
                plan.files.keys.filter { it.startsWith("$repository/.git/") && CONFIG.matches(it.removePrefix("$repository/")) }
                    .forEach { adjustConfig(folder, locate(it), windows) }
                if (windows) 0 else restoreLineEndings(folder)
            } catch (e: GitException) {
                problems.add(RestoreProblem(repository, RestoreProblemKind.GIT_SETTINGS))
                0
            }
        }
    }

    /** Windows 에서는 백신이 새 파일을 검사하는 동안 폴더 이름을 바꿀 수 없어 잠깐 기다렸다 다시 한다 */
    private fun rename(from: Path, to: Path) {
        repeat(RENAME_ATTEMPTS) {
            try {
                from.moveTo(to)
                return
            } catch (e: java.nio.file.AccessDeniedException) {
                Thread.sleep(RENAME_WAIT)
            }
        }
        from.moveTo(to)
    }

    private companion object {
        val REPOSITORY = Regex("""(.+)/\.git(/HEAD)?""")

        // 서브모듈의 설정은 바깥 저장소의 .git/modules 안에 있다
        val CONFIG = Regex("""\.git/(modules/.+/)?config""")
        const val RENAME_ATTEMPTS = 10
        const val RENAME_WAIT = 300L
    }
}

/** 쓰기 오류를 묶음의 손상과 구분한다 */
private class WriteException(val error: IOException) : RuntimeException(error)

private class FileOutput(path: Path) : FilterOutputStream(open(path)) {
    override fun write(b: ByteArray, off: Int, len: Int) = guard { out.write(b, off, len) }

    override fun close() = guard { out.close() }

    private companion object {
        fun open(path: Path): OutputStream = guard { path.createParentDirectories().outputStream(StandardOpenOption.CREATE_NEW) }
    }
}

private fun <T> guard(action: () -> T): T = try {
    action()
} catch (e: IOException) {
    throw WriteException(e)
}

/** 프로젝트 목록을 적지 않던 초기 묶음은 맨 바깥 폴더를 프로젝트로 본다 */
private fun projectNames(manifest: Manifest) =
    manifest.projects.ifEmpty { (manifest.files.map { it.path } + manifest.emptyFolders).map { it.substringBefore('/') }.distinct() }

private fun isInside(path: String, project: String) = path == project || path.startsWith("$project/")

private fun isSafe(path: String) = path.split('/').none { it.isEmpty() || it == "." || it == ".." || '\u0000' in it } &&
    // Windows 에서 다른 드라이브나 상위 폴더로 해석될 수 있다
    (OperatingSystem.detect() != OperatingSystem.WINDOWS || path.split('/').none { part -> part.split('\\').any { it == ".." } })

private fun parents(path: String) = generateSequence(path.substringBeforeLast('/', "")) { it.substringBeforeLast('/', "") }.takeWhile { it.isNotEmpty() }

private fun resolve(base: Path, path: String) = path.split('/').filter { it.isNotEmpty() }.fold(base, Path::resolve)

private fun staging(target: Path, project: String): Path = resolve(target, project).let { it.resolveSibling("${it.name}.devhaul-part") }

/** [4] Windows 에서 만들 수 있는 경로인지 */
internal fun isWindowsName(path: String) = path.split('/').none { part ->
    part.any { it < ' ' || it in "<>:\"\\|?*" } || part.endsWith('.') || part.endsWith(' ') ||
        RESERVED.matches(part.substringBefore('.').trimEnd())
}

private val RESERVED = Regex("""(?i)con|prn|aux|nul|(com|lpt)[1-9¹²³]""")
