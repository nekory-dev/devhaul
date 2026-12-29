package dev.devhaul.core.check

import dev.devhaul.core.git.UncommittedChanges
import dev.devhaul.core.git.UnpushedCommits

enum class Severity {
    /** 이 컴퓨터에만 있다 */
    DANGER,

    /** 상황에 따라 잃을 수 있다 */
    CAUTION,

    /** 조사하지 못해 알 수 없다 */
    UNKNOWN,
}

enum class FindingKind(val severity: Severity) {
    PROJECT_WITHOUT_GIT(Severity.DANGER),
    NO_REMOTE(Severity.DANGER),
    UNPUSHED_COMMITS(Severity.DANGER),
    UNCOMMITTED_CHANGES(Severity.DANGER),
    STASH(Severity.DANGER),
    KEYSTORE(Severity.DANGER),
    LOCAL_DATABASE(Severity.CAUTION),
    DOCKER_VOLUME(Severity.CAUTION),
    SECRET_KEY(Severity.CAUTION),
    SECRET_SETTING(Severity.CAUTION),
    IGNORED_FILES(Severity.CAUTION),
    FOLDER_REMOTE(Severity.CAUTION),
    CHECK_FAILED(Severity.UNKNOWN),
}

/** 찾은 문제의 내용. 화면에 보여 줄 문장은 넣지 않는다. 문장과 언어는 화면이 정한다. */
sealed class Problem(val kind: FindingKind) {
    data object ProjectWithoutGit : Problem(FindingKind.PROJECT_WITHOUT_GIT)

    data class NoRemote(val commits: Int) : Problem(FindingKind.NO_REMOTE)

    data class Unpushed(val commits: UnpushedCommits) : Problem(FindingKind.UNPUSHED_COMMITS)

    data class Uncommitted(val changes: UncommittedChanges) : Problem(FindingKind.UNCOMMITTED_CHANGES)

    data class Stash(val count: Int) : Problem(FindingKind.STASH)

    /** 원격이 모두 폴더 */
    data object FolderRemote : Problem(FindingKind.FOLDER_REMOTE)

    data object SecretSetting : Problem(FindingKind.SECRET_SETTING)

    data object SecretKey : Problem(FindingKind.SECRET_KEY)

    data object Keystore : Problem(FindingKind.KEYSTORE)

    /** @property entries 저장소 기준의 이름. 폴더는 `/` 로 끝난다 */
    data class IgnoredFiles(val entries: List<String>) : Problem(FindingKind.IGNORED_FILES)

    /**
     * @property volumes 이름 있는 볼륨
     * @property unnamedVolumes 이름 없는 볼륨의 수
     * @property usesFolder 호스트의 폴더를 연결했는지
     */
    data class LocalDatabase(
        val database: String,
        val running: Boolean,
        val volumes: List<String> = emptyList(),
        val unnamedVolumes: Int = 0,
        val usesFolder: Boolean = false,
    ) : Problem(FindingKind.LOCAL_DATABASE)

    /** @property containers 볼륨을 쓰는 컨테이너 */
    data class DockerVolume(val containers: List<String>) : Problem(FindingKind.DOCKER_VOLUME)

    data class UnnamedVolumes(val count: Int) : Problem(FindingKind.DOCKER_VOLUME)

    /** @property detail 외부 프로그램이 알려 준 원인. 번역하지 않는다 */
    data class CheckFailed(val reason: FailureReason, val detail: String? = null) : Problem(FindingKind.CHECK_FAILED)
}

enum class FailureReason {
    UNREADABLE,
    GIT_NOT_FOUND,
    GIT_FAILED,
    DOCKER_REMOTE,
    DOCKER_TIMEOUT,
    DOCKER_FAILED,
}
