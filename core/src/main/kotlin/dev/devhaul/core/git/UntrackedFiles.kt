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

/**
 * [2] Git 이 관리하는 파일과 실행 권한
 * - 커밋하지 않았어도 추가했으면 포함
 * - Windows 의 파일에는 실행 권한이 없어 Git 에 적힌 값을 쓴다
 */
internal fun findTrackedFiles(repository: Path): Map<Path, Boolean> =
    GitCommand(repository).records("ls-files", "--stage", "-z")
        .associate { repository.resolve(it.substringAfter('\t')) to it.startsWith("100755") }
