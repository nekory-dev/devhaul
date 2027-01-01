package dev.devhaul.cli

import dev.devhaul.core.check.CheckProgress
import dev.devhaul.core.check.FailureReason
import dev.devhaul.core.check.FindingKind
import dev.devhaul.core.check.Problem
import dev.devhaul.core.check.Severity

object Korean : Messages {
    override val pack = KoreanPack
    override val unpack = KoreanUnpack
    override val tools = KoreanTools
    override val verify = KoreanVerify
    override val transfer = KoreanTransfer
    override val update = KoreanUpdate
    override val appHelp = "개발 환경을 다른 컴퓨터로 안전하게 옮긴다. (개발 중)"
    override val installed = """
        devhaul 이 설치되어 있다.

          devhaul check      지금 이 컴퓨터를 반납하면 잃는 것을 찾는다
          devhaul update     새 버전이 있는지 확인하고, 묻고 나서 업데이트한다
          devhaul --help     모든 명령을 보여 준다
          devhaul --version  설치된 버전을 보여 준다
    """.trimIndent()
    override val checkHelp = "지금 이 컴퓨터를 반납하면 잃는 것을 찾는다. 읽기만 하고 아무것도 바꾸지 않는다."
    override val folderHelp = "조사할 폴더. 아래의 Git 저장소와 프로젝트를 모두 찾는다 (기본값: 현재 폴더)"
    override val jsonHelp = "다른 프로그램이 읽을 수 있게 JSON 으로 출력한다"
    override val redactHelp = "결과를 남에게 보여 줄 수 있게 폴더, 브랜치, 컨테이너, 볼륨 이름을 가린다"
    override val unsupportedSystem = "지원하지 않는 운영체제"
    override val localeWarning =
        "경고: 언어 설정이 UTF-8 이 아니어서 한글 등이 든 이름을 읽을 수 없다. 먼저 실행한다: export LC_ALL=C.UTF-8"

    override val nothingFound = "Git 저장소나 프로젝트를 찾지 못했다. 저장소 안의 폴더라면 저장소의 최상위 폴더를 지정한다."

    override fun noLosses(repositories: Int) = "저장소 ${repositories}개에서 잃을 것을 찾지 못했다."

    override val losses = "지금 이 컴퓨터를 반납하면 잃는 것"

    override fun checked(repositories: Int) = "저장소 ${repositories}개 조사"

    override fun failures(count: Int) = "조사하지 못한 곳 ${count}곳. 직접 확인해야 한다"

    override fun moreCautions(count: Int) = "주의할 곳이 ${count}곳 더 있다. 전부 보려면 --all 을 붙인다"

    override fun more(count: Int) = "외 ${count}개"

    override fun skipped(folders: String) =
        "앱 데이터, 임시 파일, 설치된 프로그램은 조사하지 않았다: $folders. 조사하려면 그 폴더를 직접 지정한다."

    override val nextStep = "다음: devhaul pack 이나 devhaul send 로 프로젝트를 옮긴다"

    override fun commandWithDashes(command: String) = "명령에는 -- 를 붙이지 않는다. 이렇게 실행한다: devhaul $command"

    override val allHelp = "목록이 길어도 줄이지 않고 모두 보여 준다"

    override fun progress(progress: CheckProgress) = when (val checked = progress.checked) {
        null -> "프로젝트를 찾는 중: 저장소 ${progress.repositories}개"
        else -> "저장소를 조사하는 중: ${progress.repositories}개 중 ${checked}개"
    }

    override val checkingDocker = "Docker 를 조사하는 중"

    override val limits = listOf(
        "원격과의 비교는 마지막 fetch 또는 push 기준이다.",
        "비밀 파일은 이름으로만 찾는다. 내용은 읽지 않는다.",
        "아직 조사하지 않는 것: 프로젝트 밖의 비밀 파일(SSH 키 등), Docker 밖의 DB, 프로젝트로 보이지 않는 폴더, bare 저장소",
    )
    override val dockerNotFound = "docker 명령을 찾지 못해 Docker 는 조사하지 않았다."

    override fun label(severity: Severity) = when (severity) {
        Severity.DANGER -> "위험"
        Severity.CAUTION -> "주의"
        Severity.UNKNOWN -> "실패"
    }

    override fun group(group: CheckGroup) = when (group) {
        CheckGroup.DANGER -> "위험"
        CheckGroup.CAUTION -> "주의"
        CheckGroup.DOCKER -> "Docker"
        CheckGroup.FAILED -> "조사하지 못함"
    }

    override fun groupHelp(group: CheckGroup) = when (group) {
        CheckGroup.DANGER -> "이 컴퓨터에만 있다. 옮기지 않고 반납하면 잃는다."
        CheckGroup.CAUTION -> "잃을 수도 있다. 필요한 것인지 확인하고 챙긴다."
        CheckGroup.DOCKER -> "DB 와 볼륨은 pack 과 send 로 옮기지 않는다. 필요하면 따로 챙긴다."
        CheckGroup.FAILED -> "안전한지 알 수 없다. 직접 확인해야 한다."
    }

    override fun projectCount(count: Int) = "프로젝트 ${count}개"
    override fun itemCount(count: Int) = "${count}개"
    override val detailsKey = "R 자세히 보기"
    override val finishKey = "Enter 끝내기"
    override val seeAgain = "전부 글로 보려면: devhaul check --all"

    override fun title(problem: Problem) = when (problem) {
        Problem.ProjectWithoutGit -> "Git 저장소가 아닌 프로젝트"
        is Problem.NoRemote -> "원격 저장소 없음"
        is Problem.Unpushed -> "푸시하지 않은 커밋 ${problem.commits.count}개"
        is Problem.Uncommitted -> "커밋하지 않은 변경"
        is Problem.Stash -> "stash ${problem.count}개"
        Problem.FolderRemote -> "원격 저장소가 폴더"
        Problem.SecretSetting -> "Git 에 없는 설정 파일"
        Problem.SecretKey -> "Git 에 없는 키 파일"
        Problem.Keystore -> "Git 에 없는 키 저장소"
        is Problem.IgnoredFiles -> "Git 이 무시함"
        is Problem.LocalDatabase -> "${problem.database} 데이터"
        is Problem.DockerVolume -> "Docker 볼륨"
        is Problem.UnnamedVolumes -> "이름 없는 볼륨 ${problem.count}개"
        is Problem.CheckFailed -> reason(problem.reason)
    }

    override fun detail(problem: Problem) = when (problem) {
        is Problem.NoRemote -> "커밋 ${problem.commits}개"
        is Problem.Unpushed ->
            (problem.commits.branches + if (problem.commits.detachedHead) listOf("브랜치 없음") else emptyList()).joinToString()
        is Problem.Uncommitted -> "수정 ${problem.changes.modified}개, 추가하지 않은 파일 ${problem.changes.untracked}개"
        is Problem.IgnoredFiles -> shorten(problem.entries, ::more)
        is Problem.LocalDatabase -> "${if (problem.running) "실행 중" else "꺼져 있음"}, ${place(problem)}"
        is Problem.DockerVolume ->
            if (problem.containers.isEmpty()) "사용하는 컨테이너 없음" else "사용하는 컨테이너: ${problem.containers.joinToString()}"
        is Problem.CheckFailed -> problem.detail.orEmpty()
        is Problem.Stash, is Problem.UnnamedVolumes, Problem.ProjectWithoutGit, Problem.FolderRemote,
        Problem.SecretSetting, Problem.SecretKey, Problem.Keystore,
        -> ""
    }

    override fun advice(kind: FindingKind) = when (kind) {
        FindingKind.KEYSTORE -> "키 저장소: 앱 서명 키라면 잃었을 때 앱을 업데이트할 수 없다."
        FindingKind.LOCAL_DATABASE -> "DB: 파일을 복사하지 말고 덤프로 옮긴다."
        FindingKind.IGNORED_FILES -> "Git 이 무시한 것 중 다시 만들 수 없는 것은 따로 챙긴다."
        FindingKind.FOLDER_REMOTE -> "원격 저장소가 이 컴퓨터의 폴더이면 함께 잃는다."
        else -> null
    }

    private fun place(database: Problem.LocalDatabase): String {
        val volumes = database.volumes + List(database.unnamedVolumes) { "(이름 없음)" }
        return when {
            volumes.isNotEmpty() -> "Docker 볼륨 ${volumes.joinToString()}"
            database.usesFolder -> "연결한 폴더"
            else -> "컨테이너 안에만 있음"
        }
    }

    private fun reason(reason: FailureReason) = when (reason) {
        FailureReason.UNREADABLE -> "열 수 없어 조사하지 못함"
        FailureReason.GIT_NOT_FOUND -> "git 을 실행할 수 없음. 설치와 PATH 를 확인한다"
        FailureReason.GIT_FAILED -> "git 으로 이 저장소를 읽지 못함"
        FailureReason.DOCKER_REMOTE -> "다른 컴퓨터의 Docker 에 연결되어 있어 이 컴퓨터의 Docker 를 조사하지 못함"
        FailureReason.DOCKER_TIMEOUT -> "응답이 없어 조사하지 못함. Docker 상태를 확인하고 다시 실행한다"
        FailureReason.DOCKER_FAILED -> "조사하지 못함. Docker 를 켜고 다시 실행한다"
    }
}
