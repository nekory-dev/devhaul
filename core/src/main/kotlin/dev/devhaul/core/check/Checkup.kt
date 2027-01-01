package dev.devhaul.core.check

import dev.devhaul.core.git.GitException
import dev.devhaul.core.git.GitNotFoundException
import dev.devhaul.core.git.RemoteLocation
import dev.devhaul.core.git.countStashes
import dev.devhaul.core.git.findRemoteLocation
import dev.devhaul.core.git.findUnpushedCommits
import dev.devhaul.core.git.readWorkingTree
import java.nio.file.Path
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

private const val MAX_PARALLEL = 8

data class Finding(val path: Path, val problem: Problem) {
    val kind get() = problem.kind
}

/**
 * @property repositories 조사한 저장소
 * @property projects Git 에 없는 프로젝트
 * @property skipped 앱의 데이터나 설치된 프로그램이라 조사하지 않은 폴더
 */
data class Checkup(
    val repositories: List<Path>,
    val projects: List<Path>,
    val findings: List<Finding>,
    val skipped: List<Path> = emptyList(),
) {
    /** 조사하지 못한 곳이 없는지 */
    val complete get() = findings.none { it.kind.severity == Severity.UNKNOWN }
}

/** 진행 상황. [checked] 가 null 이면 아직 저장소를 찾는 중 */
data class CheckProgress(val repositories: Int, val checked: Int? = null)

/**
 * [1] 반납하면 잃는 것 진단
 * - 저장소마다 git 을 여러 번 실행하므로 여러 저장소를 동시에 조사
 * - 한 저장소의 조사가 실패해도 나머지를 계속하고, 실패를 결과에 남김
 */
fun checkUp(root: Path, onProgress: (CheckProgress) -> Unit = {}): Checkup {
    val search = searchRepositories(root) { onProgress(CheckProgress(it)) }
    val unreadable = search.unreadable.map { Finding(it, Problem.CheckFailed(FailureReason.UNREADABLE)) }
    val projects = search.projects.flatMap(::checkProject)
    return Checkup(search.repositories, search.projects, projects + checkRepositories(search.repositories, onProgress) + unreadable, search.skipped)
}

/** [2] Git 에 없는 프로젝트 하나 진단 */
private fun checkProject(path: Path): List<Finding> =
    listOf(Finding(path, Problem.ProjectWithoutGit)) + checkProjectSecrets(path)

/** [3] 저장소를 동시에 진단. 결과는 저장소 순서대로 */
internal fun checkRepositories(paths: List<Path>, onProgress: (CheckProgress) -> Unit): List<Finding> {
    val checked = AtomicInteger()
    val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, MAX_PARALLEL)
    return Executors.newFixedThreadPool(threads).use { pool ->
        paths.map { pool.submit(Callable { checkRepository(it).also { onProgress(CheckProgress(paths.size, checked.incrementAndGet())) } }) }.flatMap { it.get() }
    }
}

/** [4] 저장소 하나 진단. 항목 하나가 실패해도 나머지 항목은 조사. 같은 까닭의 실패는 한 번만 알림 */
private fun checkRepository(path: Path): List<Finding> =
    listOf(::checkCommits, ::checkWorkingTree, ::checkStashes, ::checkSecrets)
        .flatMap { check ->
            try {
                check(path)
            } catch (e: GitNotFoundException) {
                listOf(Finding(path, Problem.CheckFailed(FailureReason.GIT_NOT_FOUND)))
            } catch (e: GitException) {
                listOf(Finding(path, Problem.CheckFailed(FailureReason.GIT_FAILED, e.message)))
            }
        }
        .distinctBy { (it.problem as? Problem.CheckFailed)?.reason ?: it }

private fun checkCommits(path: Path): List<Finding> {
    val remote = findRemoteLocation(path)
    val unpushed = findUnpushedCommits(path)
    return buildList {
        if (unpushed.count > 0) {
            // 원격이 없으면 모든 커밋이 여기에 해당하므로 한 건으로 합친다
            val noRemote = remote == RemoteLocation.NONE
            add(Finding(path, if (noRemote) Problem.NoRemote(unpushed.count) else Problem.Unpushed(unpushed)))
        }
        if (remote == RemoteLocation.FOLDER_ONLY) add(Finding(path, Problem.FolderRemote))
    }
}

private fun checkWorkingTree(path: Path): List<Finding> {
    val tree = readWorkingTree(path)
    val changed = tree.changes.modified + tree.changes.untracked > 0
    val uncommitted = if (changed) listOf(Finding(path, Problem.Uncommitted(tree.changes))) else emptyList()
    return uncommitted + checkIgnoredFiles(path, tree.ignored)
}

private fun checkStashes(path: Path): List<Finding> {
    val count = countStashes(path)
    return if (count == 0) emptyList() else listOf(Finding(path, Problem.Stash(count)))
}
