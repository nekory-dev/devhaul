package dev.devhaul.core.git

import java.nio.file.Path
import java.time.Instant

/**
 * 어느 원격에도 없는 커밋.
 *
 * @property count 커밋 수. 여러 브랜치에 있는 같은 커밋은 한 번만 센다
 * @property branches 이런 커밋이 들어 있는 로컬 브랜치
 * @property detachedHead 브랜치 없이 체크아웃한 상태(detached HEAD)의 커밋도 푸시하지 않았는지
 */
data class UnpushedCommits(
    val count: Int,
    val branches: List<String>,
    val detachedHead: Boolean = false,
) {
    companion object {
        val NONE = UnpushedCommits(0, emptyList())
    }
}

/**
 * [1] 푸시하지 않은 커밋 찾기
 * - 마지막으로 fetch 또는 push 했을 때의 원격 상태와 비교. 네트워크는 쓰지 않음
 * - 태그에만 있는 커밋과 stash 는 포함하지 않음
 * - 조사하지 못하면 [GitException]
 */
fun findUnpushedCommits(repository: Path): UnpushedCommits {
    val git = GitCommand(repository)
    val detached = !git.succeeds("symbolic-ref", "--quiet", "HEAD")
    val head = if (detached) git.lines("rev-parse", "--verify", "HEAD").single() else null

    val commits = git.lines("rev-list", "--branches", *listOfNotNull(head).toTypedArray(), "--not", "--remotes").toSet()
    // 브랜치의 끝 커밋이 원격에 있으면 그 앞의 커밋도 모두 원격에 있다
    val branches = git.lines("for-each-ref", "--format=%(objectname) %(refname:lstrip=2)", "refs/heads")
        .map { it.split(' ', limit = 2) }
        .filter { (tip, _) -> tip in commits }
        .map { (_, name) -> name }
    return UnpushedCommits(commits.size, branches, detachedHead = head in commits)
}

/** [2] 태그에만 있고 어느 원격 브랜치에도 없는 커밋이 있는지. 태그를 푸시했는지는 로컬에서 알 수 없어 있는 것으로 봄 */
internal fun hasUnpushedTags(repository: Path): Boolean =
    GitCommand(repository).lines("rev-list", "--max-count=1", "--tags", "--not", "--remotes").isNotEmpty()

/** [3] 로컬 브랜치의 마지막 커밋 시각. 파일의 수정 시각은 복제하거나 브랜치를 바꿀 때마다 달라져 쓰지 않음 */
internal fun lastLocalCommit(repository: Path): Instant? =
    GitCommand(repository).lines("for-each-ref", "--sort=-committerdate", "--count=1", "--format=%(committerdate:unix)", "refs/heads")
        .firstOrNull()?.toLongOrNull()?.let(Instant::ofEpochSecond)

/** [4] 로컬 브랜치에 내 커밋이 있는 날의 수. 이름이나 이메일이 지금 설정과 같으면 내 것이고, 설정이 없으면 모두 셈 */
internal fun countOwnDays(repository: Path): Int {
    val git = GitCommand(repository)
    val me = listOf("user.email", "user.name").mapNotNull { git.lines("config", "--get", it, emptyExitCode = 1).firstOrNull() }
    return git.lines("log", "--branches", "--format=%as%x1f%ae%x1f%an").map { it.split('\u001f') }
        .filter { (_, email, name) -> me.isEmpty() || email in me || name in me }
        .distinctBy { it.first() }.size
}
