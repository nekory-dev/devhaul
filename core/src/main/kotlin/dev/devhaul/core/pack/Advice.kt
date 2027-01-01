package dev.devhaul.core.pack

import dev.devhaul.core.check.FindingKind
import dev.devhaul.core.check.checkRepositories
import dev.devhaul.core.check.isRepository
import dev.devhaul.core.git.GitException
import dev.devhaul.core.git.RemoteLocation
import dev.devhaul.core.git.findRemoteLocation
import dev.devhaul.core.git.hasUnpushedTags
import dev.devhaul.core.git.lastLocalCommit
import java.nio.file.Path
import java.time.Duration
import java.time.Instant

/** 프로젝트를 두고 갔을 때 다시 구할 수 있는지 */
enum class Whereabouts {
    /** 이 컴퓨터에만 있음 */
    ONLY_HERE,

    /** 원격에 있지만 푸시하지 않은 것이나 Git 에 없는 파일이 이 컴퓨터에 있음 */
    PARTLY_HERE,

    /** 조사하지 못해 알 수 없음 */
    UNKNOWN,

    /** 마지막 fetch 나 push 기준으로 모두 원격에 있음 */
    ON_REMOTE,
}

/**
 * @property repository Git 저장소인지
 * @property lastWorked 저장소는 로컬 브랜치의 마지막 커밋, 아니면 가장 최근에 바뀐 파일의 시각
 */
data class ProjectStatus(val path: Path, val repository: Boolean, val place: Whereabouts, val lastWorked: Instant?)

/** 얼마나 가져갈지 */
enum class Amount {
    /** 원격에서 다시 받을 수 있는 오래된 것만 두고 감 */
    SAFE,

    /** Git 에 없는 오래된 것도 두고 감 */
    LIGHT,
    ALL,
}

/** 가져갈 것의 추천. 추천만 하고 정하지는 않는다. 두고 갈 것은 사용자가 승인해야 한다 */
class Advice(val projects: List<ProjectStatus>, private val now: Instant) {
    /** [1] 두고 가도 될 것. 조사하지 못했거나 날짜를 모르면 넣지 않음 */
    fun leaving(amount: Amount): List<ProjectStatus> = projects.filter {
        val old = it.lastWorked != null && it.lastWorked < now - UNTOUCHED
        old && when (amount) {
            Amount.SAFE -> it.place == Whereabouts.ON_REMOTE
            Amount.LIGHT -> it.place == Whereabouts.ON_REMOTE || !it.repository && it.place == Whereabouts.ONLY_HERE
            Amount.ALL -> false
        }
    }

    companion object {
        /** 이만큼 작업하지 않았으면 오래된 것으로 봄 */
        val UNTOUCHED: Duration = Duration.ofDays(30)
    }
}

/** [2] 프로젝트마다 다시 구할 수 있는지와 마지막 작업 시각 조사. 읽기만 하고 네트워크는 쓰지 않음 */
fun advise(plan: PackPlan, now: Instant = Instant.now()): Advice {
    val findings = checkRepositories(plan.repositories) {}
    val statuses = plan.projects.parallelStream().map { project ->
        val repository = isRepository(project)
        val inside = plan.repositories.filter { it.startsWith(project) }
        val found = findings.filter { it.path.startsWith(project) }
        val unread = found.any { it.kind == FindingKind.CHECK_FAILED } || plan.notes.any { it.kind.lost && it.path.startsWith(project) }
        try {
            val place = when {
                unread -> Whereabouts.UNKNOWN
                !repository || findRemoteLocation(project) != RemoteLocation.NETWORK -> Whereabouts.ONLY_HERE
                found.isNotEmpty() || inside.any(::hasMoreHere) -> Whereabouts.PARTLY_HERE
                else -> Whereabouts.ON_REMOTE
            }
            ProjectStatus(project, repository, place, if (repository) inside.mapNotNull(::lastLocalCommit).maxOrNull() else lastModified(plan, project))
        } catch (e: GitException) {
            ProjectStatus(project, repository, Whereabouts.UNKNOWN, null)
        }
    }.toList()
    return Advice(statuses, now)
}

/** [3] check 가 알리지 않지만 두고 가면 잃는 것. 안쪽 저장소에 원격이 없거나, 태그만 가리키는 커밋이 있는 경우 */
private fun hasMoreHere(repository: Path) = findRemoteLocation(repository) != RemoteLocation.NETWORK || hasUnpushedTags(repository)

private fun lastModified(plan: PackPlan, project: Path): Instant? {
    val files = plan.files.filter { it.path.startsWith(project) }.map { it.modified }
    val secrets = plan.secrets.filter { it.path.startsWith(project) }.map { it.modified }
    return (files + secrets).maxOrNull()?.let(Instant::ofEpochMilli)
}
