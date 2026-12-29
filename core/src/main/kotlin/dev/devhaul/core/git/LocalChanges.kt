package dev.devhaul.core.git

import java.nio.file.Path

/**
 * 커밋하지 않은 변경.
 *
 * @property modified Git 이 관리하는 파일 중 바뀐 것
 * @property untracked Git 에 추가하지 않은 파일. 무시하는 파일은 세지 않는다
 */
data class UncommittedChanges(val modified: Int, val untracked: Int)

/**
 * 작업 폴더의 상태.
 *
 * @property ignored Git 이 무시하는 파일과 폴더. 폴더는 `/` 로 끝난다
 */
internal class WorkingTree(val changes: UncommittedChanges, val ignored: List<String>)

/**
 * [1] 커밋하지 않은 변경과 무시하는 파일 찾기
 * - git 실행이 느린 환경이 있어 한 번에 조사
 * - 저장소, `.git/info/exclude`, 사용자 전역 설정의 무시 규칙을 모두 적용
 * - `ls-files --directory` 는 추가하지 않은 폴더 안의 무시된 파일을 빠뜨려서 쓰지 않음
 */
internal fun readWorkingTree(repository: Path): WorkingTree {
    val entries = GitCommand(repository)
        .records("status", "--porcelain", "--ignored=matching", "--untracked-files=all", "--no-renames", "-z")
    val (ignored, changed) = entries.partition { it.startsWith("!! ") }
    val (untracked, modified) = changed.partition { it.startsWith("?? ") }
    return WorkingTree(UncommittedChanges(modified.size, untracked.size), ignored.map { it.removePrefix("!! ") })
}

/** [2] stash 개수. stash 는 푸시해도 원격에 올라가지 않는다 */
fun countStashes(repository: Path): Int {
    val git = GitCommand(repository)
    if (!git.succeeds("rev-parse", "--verify", "--quiet", "refs/stash")) return 0
    return git.lines("rev-list", "--walk-reflogs", "refs/stash").size
}
