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
 * @property unreadable 열 수 없어 조사하지 못한 위치
 */
internal class RepositorySearch(val repositories: List<Path>, val unreadable: List<Path>)

/**
 * [1] 폴더 아래의 Git 저장소 찾기
 * - 저장소 안의 저장소(서브모듈 등)도 찾음
 * - 링크를 따라가지 않음. `node_modules` 는 들어가지 않음
 * - 작업 폴더가 없는 저장소(bare)는 찾지 않음
 */
internal fun searchRepositories(root: Path): RepositorySearch {
    val repositories = mutableListOf<Path>()
    val unreadable = mutableListOf<Path>()
    Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
            // Windows 의 정션은 링크가 아니라 isOther 로 표시된다
            if (dir != root && (attrs.isOther || dir.name in SKIPPED)) return FileVisitResult.SKIP_SUBTREE
            if (dir.resolve(".git").exists(LinkOption.NOFOLLOW_LINKS)) repositories.add(dir)
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
            unreadable.add(file)
            return FileVisitResult.CONTINUE
        }

        override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
            if (exc != null) unreadable.add(dir)
            return FileVisitResult.CONTINUE
        }
    })
    return RepositorySearch(repositories.sorted(), unreadable.sorted())
}

private val SKIPPED = setOf(".git", "node_modules")
