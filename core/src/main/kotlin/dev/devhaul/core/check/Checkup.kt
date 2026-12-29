package dev.devhaul.core.check

import dev.devhaul.core.git.GitException
import dev.devhaul.core.git.RemoteLocation
import dev.devhaul.core.git.countStashes
import dev.devhaul.core.git.findRemoteLocation
import dev.devhaul.core.git.findUncommittedChanges
import dev.devhaul.core.git.findUnpushedCommits
import java.nio.file.Path

enum class Severity {
    /** 이 컴퓨터에만 있다 */
    DANGER,

    /** 상황에 따라 잃을 수 있다 */
    CAUTION,

    /** 조사하지 못해 알 수 없다 */
    UNKNOWN,
}

enum class FindingKind(val severity: Severity) {
    NO_REMOTE(Severity.DANGER),
    UNPUSHED_COMMITS(Severity.DANGER),
    UNCOMMITTED_CHANGES(Severity.DANGER),
    STASH(Severity.DANGER),
    KEYSTORE(Severity.DANGER),
    SECRET_KEY(Severity.CAUTION),
    SECRET_SETTING(Severity.CAUTION),
    FOLDER_REMOTE(Severity.CAUTION),
    CHECK_FAILED(Severity.UNKNOWN),
}

data class Finding(val kind: FindingKind, val path: Path, val message: String)

data class Checkup(val repositories: List<Path>, val findings: List<Finding>) {
    /** 조사하지 못한 곳이 없는지 */
    val complete get() = findings.none { it.kind.severity == Severity.UNKNOWN }
}

/**
 * [1] 반납하면 잃는 것 진단
 * - 한 저장소의 조사가 실패해도 나머지를 계속하고, 실패를 결과에 남김
 */
fun checkUp(root: Path): Checkup {
    val search = searchRepositories(root)
    val unreadable = search.unreadable.map { Finding(FindingKind.CHECK_FAILED, it, "열 수 없어 조사하지 못함") }
    return Checkup(search.repositories, search.repositories.flatMap(::checkRepository) + unreadable)
}

/** [2] 저장소 하나 진단. 항목 하나가 실패해도 나머지 항목은 조사 */
private fun checkRepository(path: Path): List<Finding> =
    listOf(::checkCommits, ::checkChanges, ::checkStashes, ::checkSecrets)
        .flatMap { check ->
            try {
                check(path)
            } catch (e: GitException) {
                listOf(Finding(FindingKind.CHECK_FAILED, path, e.message.orEmpty()))
            }
        }
        .distinct()

private fun checkCommits(path: Path): List<Finding> {
    val remote = findRemoteLocation(path)
    val unpushed = findUnpushedCommits(path)
    val places = unpushed.branches + if (unpushed.detachedHead) listOf("브랜치 없음") else emptyList()
    return buildList {
        if (unpushed.count > 0) {
            // 원격이 없으면 모든 커밋이 여기에 해당하므로 한 건으로 합친다
            if (remote == RemoteLocation.NONE) {
                add(Finding(FindingKind.NO_REMOTE, path, "원격 저장소 없음 (커밋 ${unpushed.count}개)"))
            } else {
                val message = "푸시하지 않은 커밋 ${unpushed.count}개 (${places.joinToString()})"
                add(Finding(FindingKind.UNPUSHED_COMMITS, path, message))
            }
        }
        if (remote == RemoteLocation.FOLDER_ONLY) {
            add(Finding(FindingKind.FOLDER_REMOTE, path, "원격 저장소가 폴더. 이 컴퓨터에 있으면 함께 잃음"))
        }
    }
}

private fun checkChanges(path: Path): List<Finding> {
    val (modified, untracked) = findUncommittedChanges(path)
    if (modified + untracked == 0) return emptyList()
    val message = "커밋하지 않은 변경 (수정 ${modified}개, 추가하지 않은 파일 ${untracked}개)"
    return listOf(Finding(FindingKind.UNCOMMITTED_CHANGES, path, message))
}

private fun checkStashes(path: Path): List<Finding> {
    val count = countStashes(path)
    return if (count == 0) emptyList() else listOf(Finding(FindingKind.STASH, path, "stash ${count}개"))
}
