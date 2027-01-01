package dev.devhaul.core.check

import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.exists
import kotlin.io.path.name

/**
 * @property repositories 찾은 저장소. 경로 순서
 * @property projects 저장소에 들어 있지 않은 프로젝트 폴더. 경로 순서
 * @property unreadable 열 수 없어 조사하지 못한 위치
 * @property skipped 앱의 데이터나 설치된 프로그램이라 들어가지 않은 폴더
 */
internal class RepositorySearch(
    val repositories: List<Path>,
    val projects: List<Path>,
    val unreadable: List<Path>,
    val skipped: List<Path>,
) {
    /** 다른 저장소나 프로젝트에 들어 있지 않은 것 */
    val outermost: List<Path>
        get() {
            val found = (repositories + projects).sorted()
            return found.filter { path -> found.none { it != path && path.startsWith(it) } }
        }
}

/** 폴더 아래의 저장소와 Git 에 없는 프로젝트 */
fun findProjects(root: Path): List<Path> = searchRepositories(root).outermost

/**
 * [1] 폴더 아래의 Git 저장소와 Git 에 없는 프로젝트 찾기
 * - 저장소 안의 저장소(서브모듈 등)도 찾음
 * - 프로젝트는 빌드 파일, Compose 파일, `.env` 로 판별하고 가장 바깥 폴더만 알림. 숨김 폴더와 다시 만들 수 있는 폴더 안은 제외
 * - 링크를 따라가지 않음. `node_modules` 는 들어가지 않음
 * - 작업 폴더가 없는 저장소(bare)는 찾지 않음
 * - 앱의 데이터, 임시 폴더, 설치된 프로그램에는 들어가지 않고 어디인지 알림
 *
 * @param onFound 저장소를 찾을 때마다 지금까지 찾은 수
 */
internal fun searchRepositories(root: Path, system: Set<Path> = systemFolders(), onFound: (Int) -> Unit = {}): RepositorySearch {
    val repositories = mutableListOf<Path>()
    val projects = mutableListOf<Path>()
    val unreadable = mutableListOf<Path>()
    val skipped = mutableListOf<Path>()
    // 이 폴더를 나갈 때까지 프로젝트를 찾지 않는다. 저장소나 이미 찾은 프로젝트의 안쪽이다
    var covered: Path? = root.takeIf(::isInsideRepository)

    Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
            if (dir != root && (isJunction(attrs) || dir.name in SKIPPED)) return FileVisitResult.SKIP_SUBTREE
            val repository = isRepository(dir)
            val project = covered == null && !repository && PROJECT_FILES.any { dir.resolve(it).exists() }
            if (dir != root && (dir in system || covered == null && !repository && !project && isInstalledProgram(dir))) {
                skipped.add(dir)
                return FileVisitResult.SKIP_SUBTREE
            }
            if (repository) {
                repositories.add(dir)
                onFound(repositories.size)
            }
            if (covered == null) {
                val ignored = dir != root && isNotUserProject(dir.name)
                if (project && !ignored) projects.add(dir)
                if (repository || project || ignored) covered = dir
            }
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
            // `My Documents` 같은 Windows 의 옛 이름은 열 수 없는 정션이다. 진짜 폴더는 따로 조사한다
            if (!isJunction(file)) unreadable.add(file)
            return FileVisitResult.CONTINUE
        }

        override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
            if (exc != null) unreadable.add(dir)
            if (dir == covered) covered = null
            return FileVisitResult.CONTINUE
        }
    })
    return RepositorySearch(repositories.sorted(), projects.sorted(), unreadable.sorted(), skipped.sorted())
}

/**
 * [2] Git 에 없는 프로젝트의 파일 목록
 * - 안쪽 저장소와 다시 만들 수 있는 폴더는 제외
 * - 열 수 없는 폴더는 [searchRepositories] 가 이미 알리므로 넘어감
 */
internal fun projectFiles(project: Path): List<Path> {
    val files = mutableListOf<Path>()
    Files.walkFileTree(project, object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes) =
            if (dir != project && (isJunction(attrs) || dir.name in GENERATED_FOLDERS || isRepository(dir))) {
                FileVisitResult.SKIP_SUBTREE
            } else {
                FileVisitResult.CONTINUE
            }

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            files.add(file)
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE

        override fun postVisitDirectory(dir: Path, exc: IOException?) = FileVisitResult.CONTINUE
    })
    return files.sorted()
}

internal fun isRepository(dir: Path) = dir.resolve(".git").exists(LinkOption.NOFOLLOW_LINKS)

private fun isInsideRepository(dir: Path) = generateSequence(dir.parent) { it.parent }.any(::isRepository)

/** Windows 의 정션은 링크가 아니라 isOther 로 표시된다 */
internal fun isJunction(attrs: BasicFileAttributes) = attrs.isOther

internal fun isJunction(path: Path) = try {
    Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS).let { it.isDirectory && isJunction(it) }
} catch (_: IOException) {
    false
}

private fun isNotUserProject(name: String) = name.startsWith(".") || name in GENERATED_FOLDERS

private val SKIPPED = setOf(".git", "node_modules")

internal val PROJECT_FILES = listOf(
    "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts", "pom.xml",
    "package.json", "pyproject.toml", "requirements.txt", "go.mod", "Cargo.toml",
    "compose.yaml", "compose.yml", "docker-compose.yaml", "docker-compose.yml", ".env",
)
