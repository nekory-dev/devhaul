package dev.devhaul.core.git

import java.nio.file.Path

/**
 * [1] Git 에 없는 파일 찾기
 * - 무시하는 파일도 포함
 * - [excludedFolders] 는 어느 깊이에 있어도 제외. 안쪽 저장소의 파일도 제외
 */
internal fun findUntrackedFiles(repository: Path, excludedFolders: Set<String>): List<Path> {
    val excludes = excludedFolders.map { ":(exclude,glob)**/$it/**" }
    return GitCommand(repository)
        .records("ls-files", "--others", "-z", "--", ".", *excludes.toTypedArray())
        .filterNot { it.endsWith("/") }
        .map(repository::resolve)
}

/** [2] Git 이 관리하는 파일. 커밋하지 않았어도 추가했으면 포함 */
internal fun findTrackedFiles(repository: Path): Set<Path> =
    GitCommand(repository).records("ls-files", "-z").mapTo(HashSet(), repository::resolve)
