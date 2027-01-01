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
 * @property evidence 조사하지 못했으면 null
 */
data class ProjectStatus(
    val path: Path,
    val repository: Boolean,
    val place: Whereabouts,
    val lastWorked: Instant?,
    val evidence: Evidence? = null,
)

/** 근거로 짐작한 것. 사용자가 고르는 데 참고할 뿐임 */
enum class Mark { NEEDED, UNSURE, UNNEEDED }

/** 얼마나 가져갈지 */
enum class Amount {
    /** 원격에서 다시 받을 수 있는 오래된 것만 두고 감 */
    SAFE,

    /** Git 에 없고 필요 없어 보이는 것도 두고 감 */
    LIGHT,
    ALL,
}

/** 가져갈 것의 추천. 추천만 하고 정하지는 않는다. 두고 갈 것은 사용자가 승인해야 한다 */
class Advice(val projects: List<ProjectStatus>, private val now: Instant) {
    /** [1] 두고 가도 될 것. 조사하지 못했거나 날짜를 모르거나 필요해 보이는 것은 넣지 않음 */
    fun leaving(amount: Amount): List<ProjectStatus> = projects.filter {
        val mark = mark(it)
        val again = it.place == Whereabouts.ON_REMOTE && mark != Mark.NEEDED && it.lastWorked != null && it.lastWorked < now - UNTOUCHED
        when (amount) {
            Amount.SAFE -> again
            Amount.LIGHT -> again || !it.repository && it.place == Whereabouts.ONLY_HERE && mark == Mark.UNNEEDED
            Amount.ALL -> false
        }
    }

    /**
     * [2] 필요해 보이는지. 필요한 것을 필요 없다고 하는 실수가 가장 나쁘므로, 애매하면 모른다고 함
     * - 이번 주에 작업했으면 다른 근거와 상관없이 필요함
     * - 푸시하지 않은 것이 있거나 문서나 그림이 많으면 필요 없다고 하지 않음
     */
    fun mark(project: ProjectStatus): Mark {
        val evidence = project.evidence ?: return Mark.UNSURE
        val last = project.lastWorked ?: return Mark.UNSURE
        if (project.place == Whereabouts.UNKNOWN) return Mark.UNSURE
        val empty = evidence.lines < FEW_LINES
        val kept = project.place == Whereabouts.PARTLY_HERE || evidence.other >= MUCH_ELSE
        val score = score(project, evidence)
        return when {
            last > now - BUSY -> if (empty) Mark.UNSURE else Mark.NEEDED
            score >= 4 -> Mark.NEEDED
            kept -> Mark.UNSURE
            empty || score <= 1 && last < now - UNTOUCHED -> Mark.UNNEEDED
            else -> Mark.UNSURE
        }
    }

    private fun score(project: ProjectStatus, evidence: Evidence): Int {
        val days = if (evidence.days >= 7) 2 else if (evidence.days >= 3) 1 else 0
        val lines = if (evidence.lines >= 3000) 2 else if (evidence.lines >= 1000) 1 else 0
        return days + lines + listOf(project.repository, evidence.readme, evidence.deployment, evidence.settings).count { it }
    }

    companion object {
        /** 이만큼 작업하지 않았으면 오래된 것으로 봄 */
        val UNTOUCHED: Duration = Duration.ofDays(30)

        /** 이만큼 안에 작업했으면 지금 하는 일로 봄 */
        private val BUSY = Duration.ofDays(7)

        /** 이보다 적으면 만들기만 하고 거의 쓰지 않은 것으로 봄 */
        const val FEW_LINES = 100
        private const val MUCH_ELSE = 200 * 1024L
    }
}

/** [3] 프로젝트마다 다시 구할 수 있는지와 필요한지 짐작할 근거 조사. 읽기만 하고 네트워크는 쓰지 않음 */
fun advise(plan: PackPlan, now: Instant = Instant.now()): Advice {
    val findings = checkRepositories(plan.repositories) {}
    val files = filesByProject(plan)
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
            val last = if (repository) inside.mapNotNull(::lastLocalCommit).maxOrNull() else lastModified(plan, project, files[project].orEmpty())
            ProjectStatus(project, repository, place, last, collectEvidence(plan, project, files[project].orEmpty(), repository))
        } catch (e: GitException) {
            ProjectStatus(project, repository, Whereabouts.UNKNOWN, null)
        }
    }.toList()
    return Advice(statuses, now)
}

/** [4] check 가 알리지 않지만 두고 가면 잃는 것. 안쪽 저장소에 원격이 없거나, 태그만 가리키는 커밋이 있는 경우 */
private fun hasMoreHere(repository: Path) = findRemoteLocation(repository) != RemoteLocation.NETWORK || hasUnpushedTags(repository)

/** 파일은 프로젝트마다 이어져 있으므로 바로 앞의 프로젝트부터 봄. `.git` 안의 파일이 많아 프로젝트마다 전부 훑으면 느림 */
private fun filesByProject(plan: PackPlan): Map<Path, List<PackFile>> {
    var current = plan.projects.firstOrNull() ?: return emptyMap()
    return plan.files.groupBy { file ->
        if (!file.path.startsWith(current)) current = plan.projects.first { file.path.startsWith(it) }
        current
    }
}

private fun lastModified(plan: PackPlan, project: Path, inside: List<PackFile>): Instant? {
    val files = inside.map { it.modified }
    val secrets = plan.secrets.filter { it.path.startsWith(project) }.map { it.modified }
    return (files + secrets).maxOrNull()?.let(Instant::ofEpochMilli)
}
