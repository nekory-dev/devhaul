package dev.devhaul.core.pack

import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.check.PROJECT_FILES
import dev.devhaul.core.check.SecretKind
import dev.devhaul.core.check.isJunction
import dev.devhaul.core.check.isRegenerated
import dev.devhaul.core.check.isRepository
import dev.devhaul.core.check.projectSecretKind
import dev.devhaul.core.check.searchRepositories
import dev.devhaul.core.check.secretKind
import dev.devhaul.core.git.GitException
import dev.devhaul.core.git.findTrackedFiles
import dev.devhaul.core.git.readWorkingTree
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.isSymbolicLink
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

/**
 * @property modified 마지막으로 바뀐 시각(밀리초)
 * @property executable Git 에 적힌 실행 권한. Git 이 관리하지 않으면 null
 * @property stored 묶음에 적을 위치. macOS 에서는 디스크의 이름과 글자가 다를 수 있음
 */
data class PackFile(val path: Path, val size: Long, val executable: Boolean? = null, val stored: Path = path, val modified: Long = 0)

/** @property bulk 한꺼번에 고르기에 넣어도 되는지. 키는 하나씩만 고른다 */
data class SecretFile(val path: Path, val size: Long, val modified: Long, val bulk: Boolean)

/** @property lost 옮기려 했지만 못 옮긴 것인지. 일부러 뺀 것과 구분한다 */
enum class NoteKind(val lost: Boolean = false) {
    /** 다시 만들 수 있어 뺌 */
    REGENERATED,

    /** 고르지 않은 비밀 파일 */
    SECRET,

    /** 다른 폴더로 이어지는 Windows 정션. 가리키는 폴더는 묶지 않음 */
    JUNCTION,

    /** 묶었지만 Git 정보가 묶음 밖에 있어 새 컴퓨터에서 이어지지 않음 */
    GIT_ELSEWHERE,

    /** 소켓처럼 파일이 아닌 것 */
    SPECIAL,
    UNREADABLE(lost = true),

    /** git 으로 읽을 수 없어 비밀 파일을 가려낼 수 없는 저장소. 통째로 뺌 */
    GIT_FAILED(lost = true),
}

data class PackNote(val path: Path, val kind: NoteKind)

/**
 * 묶을 것과 뺄 것.
 *
 * @property base 묶음 안 경로의 기준 폴더
 * @property projects 묶는 저장소와 프로젝트
 * @property links 심볼릭 링크. 따라가지 않고 가리키는 곳만 적는다
 * @property secrets 사용자가 골라야 묶는 파일
 * @property outside 프로젝트가 아니어서 묶지 않는 파일과 폴더
 * @property extras [projects] 에 든 것 중 프로젝트가 아닌 파일과 폴더. [withExtras] 로만 생김
 * @property skipped 앱의 데이터나 설치된 프로그램이라 조사하지 않은 폴더
 * @property repositories 묶는 것 안의 모든 저장소
 */
data class PackPlan(
    val base: Path,
    val projects: List<Path>,
    val files: List<PackFile>,
    val emptyFolders: List<Path>,
    val links: List<Path>,
    val secrets: List<SecretFile>,
    val notes: List<PackNote>,
    val outside: List<Path>,
    val repositories: List<Path> = emptyList(),
    val extras: Set<Path> = emptySet(),
    internal val skipped: List<Path> = emptyList(),
    internal val system: OperatingSystem? = OperatingSystem.detect(),
) {
    /** 고른 프로젝트만 남긴다. 뺀 프로젝트 안의 것은 알림에서도 뺀다 */
    fun only(chosen: Set<Path>): PackPlan {
        val removed = projects - chosen
        fun kept(path: Path) = removed.none { path.startsWith(it) }
        return copy(
            projects = projects.filter { it in chosen },
            files = files.filter { kept(it.path) },
            emptyFolders = emptyFolders.filter(::kept),
            links = links.filter(::kept),
            secrets = secrets.filter { kept(it.path) },
            notes = notes.filter { kept(it.path) },
            repositories = repositories.filter(::kept),
            outside = (outside + removed.filter { it in extras }).sorted(),
            extras = extras.filterTo(LinkedHashSet(), ::kept),
        )
    }

    /** 프로젝트가 아니지만 사용자가 골라 묶을 수 있는 것. 숨긴 것, 링크, 앱의 폴더, 다시 만들 수 있는 것은 아님 */
    val takeable: List<Path> get() = outside.filter { it !in skipped && isTakeable(it) }

    /** 프로젝트가 아닌 것도 고를 수 있게 [projects] 에 더함. 그 안의 비밀 파일도 골라야 묶음 */
    fun withExtras(): PackPlan {
        val extras = takeable
        val collector = Collector(emptyList(), system)
        extras.forEach(collector::collect)
        return copy(
            projects = projects + extras,
            files = files + collector.files,
            emptyFolders = emptyFolders + collector.emptyFolders,
            links = links + collector.links,
            secrets = secrets + collector.secrets,
            notes = (notes + collector.notes).distinct().sortedBy { it.path },
            outside = outside - extras.toSet(),
            extras = extras.toSet(),
        )
    }
}

/** [1] 폴더 아래의 저장소와 프로젝트를 묶는 계획. 읽기만 함 */
fun planPack(root: Path): PackPlan = planPack(root, OperatingSystem.detect())

internal fun planPack(root: Path, system: OperatingSystem?): PackPlan {
    val search = searchRepositories(root)
    val projects = search.outermost
    val collector = Collector(search.repositories, system)
    projects.forEach(collector::collect)
    return PackPlan(
        base = if (root in projects) root.parent ?: root else root,
        projects = projects,
        files = collector.files,
        emptyFolders = collector.emptyFolders,
        links = collector.links,
        secrets = collector.secrets,
        notes = (collector.notes + search.unreadable.map { PackNote(it, NoteKind.UNREADABLE) }).distinct().sortedBy { it.path },
        outside = if (projects.isEmpty()) emptyList() else findOutside(root, projects),
        repositories = search.repositories,
        skipped = search.skipped,
        system = system,
    )
}

/** [2] 프로젝트에 들어 있지 않은 것. 프로젝트가 하나도 없는 가장 바깥 폴더까지만 알림 */
private fun findOutside(dir: Path, projects: List<Path>): List<Path> {
    if (dir in projects) return emptyList()
    val children = try {
        dir.listDirectoryEntries().sorted()
    } catch (e: IOException) {
        return emptyList() // 열 수 없는 폴더는 searchRepositories 가 이미 알린다
    }
    return children.flatMap { child -> if (projects.any { it.startsWith(child) }) findOutside(child, projects) else listOf(child) }
}

private fun isTakeable(path: Path): Boolean = try {
    val hidden = path.name.startsWith(".") || Files.isHidden(path)
    !hidden && !path.isSymbolicLink() && !isJunction(path) && path.name !in TOOL_FOLDERS && (path.isDirectory() || path.isRegularFile())
} catch (e: IOException) {
    false
}

private val TOOL_FOLDERS = setOf("node_modules", ".gradle", ".venv", "venv")

/** 프로젝트의 파일을 묶을 것, 비밀 파일, 뺄 것으로 나눈다. */
private class Collector(private val repositories: List<Path>, private val system: OperatingSystem?) {
    val files = mutableListOf<PackFile>()
    val emptyFolders = mutableListOf<Path>()
    val links = mutableListOf<Path>()
    val secrets = mutableListOf<SecretFile>()
    val notes = mutableListOf<PackNote>()

    private class Repository(val path: Path, val tracked: Map<Path, TrackedFile>, val regenerated: Set<Path>)

    /** @property path Git 에 적힌 그대로의 위치 */
    private class TrackedFile(val path: Path, val executable: Boolean)

    fun collect(project: Path) {
        // 저장소 안의 저장소는 자기 규칙을 따르므로 가장 안쪽 것을 쓴다
        val repositories = ArrayDeque<Repository>()

        Files.walkFileTree(project, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (dir != project && isJunction(attrs)) return skip(dir, NoteKind.JUNCTION)
                if (isRepository(dir)) {
                    val repository = try {
                        read(dir)
                    } catch (e: GitException) {
                        return skip(dir, NoteKind.GIT_FAILED)
                    }
                    if (hasGitElsewhere(dir, project)) notes.add(PackNote(dir, NoteKind.GIT_ELSEWHERE))
                    repositories.addLast(repository)
                } else if (dir != project && isRegenerated(dir, repositories.lastOrNull())) {
                    return skip(dir, NoteKind.REGENERATED)
                }
                return FileVisitResult.CONTINUE
            }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                val repository = repositories.lastOrNull()
                val kind = secretKind(file, repository)
                when {
                    attrs.isSymbolicLink -> links.add(file)
                    !attrs.isRegularFile -> notes.add(PackNote(file, NoteKind.SPECIAL))
                    repository != null && composed(file, system) in repository.regenerated -> notes.add(PackNote(file, NoteKind.REGENERATED))
                    kind != null -> {
                        val bulk = kind == SecretKind.ENVIRONMENT || kind == SecretKind.SPRING_SETTING
                        secrets.add(SecretFile(file, attrs.size(), attrs.lastModifiedTime().toMillis(), bulk))
                    }
                    else -> {
                        val tracked = repository?.tracked?.get(composed(file, system))
                        val stored = tracked?.path ?: composed(file, system)
                        files.add(PackFile(file, attrs.size(), tracked?.executable, stored, attrs.lastModifiedTime().toMillis()))
                    }
                }
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                notes.add(PackNote(file, NoteKind.UNREADABLE))
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) notes.add(PackNote(dir, NoteKind.UNREADABLE))
                // .git 의 빈 폴더가 없으면 git 이 저장소로 알아보지 못할 수 있다
                if (exc == null && isEmpty(dir)) emptyFolders.add(dir)
                if (repositories.lastOrNull()?.path == dir) repositories.removeLast()
                return FileVisitResult.CONTINUE
            }
        })
    }

    private fun skip(dir: Path, kind: NoteKind): FileVisitResult {
        notes.add(PackNote(dir, kind))
        return FileVisitResult.SKIP_SUBTREE
    }

    private fun read(path: Path): Repository {
        val ignored = readWorkingTree(path).ignored.filter(::isRegenerated)
        val root = composed(path, system)
        val tracked = findTrackedFiles(path).entries.associate { (file, executable) ->
            composed(file, system) to TrackedFile(root.resolve(path.relativize(file)), executable)
        }
        return Repository(path, tracked, ignored.mapTo(HashSet()) { composed(path.resolve(it), system) })
    }

    /**
     * [1] 다시 만들 수 있는 폴더인지
     * - 저장소에서는 Git 도 무시할 때만. 직접 쓴 코드가 든 `build` 폴더를 빼지 않기 위해서임
     * - Git 이 없는 프로젝트에서는 `build` 와 `target` 이 빌드 파일 옆에 있을 때만
     * - 안쪽에 저장소가 있으면 빼지 않음
     */
    private fun isRegenerated(dir: Path, repository: Repository?): Boolean {
        val matches = when {
            repository != null -> composed(dir, system) in repository.regenerated
            dir.name in BUILD_FOLDERS -> PROJECT_FILES.any { dir.resolveSibling(it).exists() }
            else -> dir.name in TOOL_FOLDERS
        }
        return matches && repositories.none { it.startsWith(dir) }
    }

    /** [2] 골라야 묶는 비밀 파일인지. Git 이 관리하는 파일은 이미 커밋에 들어 있으므로 묻지 않음 */
    private fun secretKind(file: Path, repository: Repository?): SecretKind? = when {
        repository == null -> projectSecretKind(file.name)
        file.startsWith(repository.path.resolve(".git")) || composed(file, system) in repository.tracked -> null
        else -> secretKind(file.name)
    }

    private companion object {
        val BUILD_FOLDERS = setOf("build", "target")
    }
}

/** [3] Git 정보가 다른 폴더에 있는지. 연결된 작업 폴더(worktree)와 객체를 빌려 쓰는 저장소가 해당 */
private fun hasGitElsewhere(repository: Path, project: Path): Boolean {
    val git = repository.resolve(".git")
    return try {
        if (git.isDirectory()) return git.resolve("objects/info/alternates").exists()
        if (!git.isRegularFile()) return true
        val target = Path.of(git.readText().removePrefix("gitdir:").trim())
        target.isAbsolute || !repository.resolve(target).normalize().startsWith(project)
    } catch (e: IOException) {
        true
    } catch (e: InvalidPathException) {
        true
    }
}

private fun isEmpty(dir: Path) = Files.newDirectoryStream(dir).use { !it.iterator().hasNext() }
