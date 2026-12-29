package dev.devhaul.core.git

import java.nio.file.Path

/**
 * 커밋하지 않은 변경.
 *
 * @property modified Git 이 관리하는 파일 중 바뀐 것
 * @property untracked Git 에 추가하지 않은 파일. 무시하는 파일은 세지 않는다
 */
data class UncommittedChanges(val modified: Int, val untracked: Int)

/** [1] 커밋하지 않은 변경 찾기 */
fun findUncommittedChanges(repository: Path): UncommittedChanges {
    val (untracked, modified) = GitCommand(repository)
        .lines("status", "--porcelain", "--untracked-files=all", "--no-renames")
        .partition { it.startsWith("??") }
    return UncommittedChanges(modified.size, untracked.size)
}

/** [2] stash 개수. stash 는 푸시해도 원격에 올라가지 않는다 */
fun countStashes(repository: Path): Int {
    val git = GitCommand(repository)
    if (!git.succeeds("rev-parse", "--verify", "--quiet", "refs/stash")) return 0
    return git.lines("rev-list", "--walk-reflogs", "refs/stash").size
}
