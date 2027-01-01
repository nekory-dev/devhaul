package dev.devhaul.cli

import dev.devhaul.core.pack.Amount
import dev.devhaul.core.pack.Mark
import dev.devhaul.core.pack.NoteKind
import dev.devhaul.core.pack.ProjectStatus
import dev.devhaul.core.pack.Whereabouts
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/** pack 명령의 문장. */
interface PackMessages {
    val help: String
    val folderHelp: String
    val toHelp: String
    val previewHelp: String
    val withSecretsHelp: String
    val secretHelp: String
    val yesHelp: String

    val nothingToPack: String
    fun summary(projects: Int, files: Int, size: String): String
    /** 묶음을 풀 때 보여 주는 설명 */
    fun note(kind: NoteKind): String

    /** 묶을 때 보여 주는 이유. 묶지 않는다는 말은 제목에 있다 */
    fun reason(kind: NoteKind): String
    val stayingTitle: String
    val failedTitle: String
    val outside: String
    val projects: String

    /** 프로젝트가 아니지만 골라서 묶는 것 */
    val extras: String
    val notProject: String
    val secrets: String
    val keyOnly: String
    val secretHint: String

    /** pack 이 다루지 않는 것 */
    val limits: String
    fun more(count: Int): String

    val pickTitle: String
    /** 고를 때 쓰는 키. [arrows] 는 화살표나 그것을 뜻하는 말 */
    fun pickKeys(arrows: String?): String

    /** 끝낼 때 쓰는 키 */
    val pickEndKeys: String
    val pickSecret: String
    val pickKey: String
    val pickNothing: String
    fun pickCount(projects: Int, allProjects: Int, secrets: Int, allSecrets: Int, extras: Int, size: String): String

    /** 가져갈 것을 추천하는 화면 */
    val checkingProjects: String
    val amountTitle: String
    fun amount(amount: Amount): String
    fun amountHelp(amount: Amount, days: Long): String
    fun amountSize(projects: Int, size: String): String
    fun taking(projects: Int): String
    fun leaving(projects: Int): String
    fun secretsLater(count: Int): String
    fun moveKeys(arrows: String?): String

    /** 목록을 넘기는 키. [arrows] 는 좌우 화살표 */
    fun turnKeys(arrows: String?): String
    fun lossCount(count: Int): String

    /** 이유 보기 */
    val reasonsKey: String
    val reasonsTitle: String
    val backKey: String
    fun scrollKeys(arrows: String?): String
    fun place(place: Whereabouts): String

    /** 며칠 전에 작업했는지. 오늘이면 0 */
    fun lastCommit(days: Long): String
    fun lastChange(days: Long): String
    val neverWorked: String

    /** 필요해 보이는지와 그렇게 본 이유 */
    fun mark(mark: Mark): String
    fun linesOfCode(lines: Int): String
    fun daysWorked(days: Int): String
    val hasDeployment: String
    val hasSettings: String

    /** 두고 갈 것을 승인받기 전에 보여 주는 제목 */
    fun leftBehind(place: Whereabouts): String
    fun approveLoss(count: Int): String
    fun approveLeaving(count: Int): String

    val preview: String
    fun unknownSecret(name: String): String
    fun confirmSecrets(count: Int): String
    val confirmNeeded: String
    val cancelled: String

    val askFolder: String
    val noFolder: String
    fun password(minimum: Int): String
    val passwordAgain: String
    val passwordMismatch: String
    fun passwordTooShort(minimum: Int): String
    val passwordUnreadable: String
    val tryAgain: String
    val nothingWritten: String

    fun packing(project: String): String
    val verifying: String
    fun done(path: String, files: Int, size: String): String
    val keepPassword: String
    fun changed(path: String): String
    fun destinationInside(project: String): String
    fun failed(reason: String): String
    val verifyFailed: String
}

object EnglishPack : PackMessages {
    override val help = "Pack your projects into one encrypted file for the new computer. Asks what to pack and where to save it."
    override val folderHelp = "Folder to pack. Includes all Git repositories and projects under it (default: current folder)"
    override val toHelp = "Folder or USB drive to save the encrypted file in. Asks if left out"
    override val previewHelp = "Only show what would be packed. Writes nothing"
    override val withSecretsHelp = "Also pack all secret settings such as .env. Does not include keys"
    override val secretHelp = "Also pack this secret file, or the secret settings of this project. Repeatable. Keys must be named one by one"
    override val yesHelp = "Do not show the list to choose from, and do not ask before packing all secret settings"

    override val nothingToPack = "No Git repository or project found. If this folder is inside a repository, use the top folder of that repository."
    override fun summary(projects: Int, files: Int, size: String) =
        "To pack: ${count(projects, "project")}, ${count(files, "file")}, $size"

    override fun note(kind: NoteKind) = when (kind) {
        NoteKind.REGENERATED -> "Not packed, can be recreated"
        NoteKind.SECRET -> "Not packed, secret file"
        NoteKind.JUNCTION -> "Not packed, junction to another folder"
        NoteKind.GIT_ELSEWHERE -> "Packed, but its Git data is in another folder. Git will not work there on the new computer"
        NoteKind.SPECIAL -> "Not packed, not a regular file"
        NoteKind.UNREADABLE -> "COULD NOT BE PACKED, cannot be opened"
        NoteKind.GIT_FAILED -> "COULD NOT BE PACKED, git cannot read this repository"
    }

    override fun reason(kind: NoteKind) = when (kind) {
        NoteKind.REGENERATED -> "Can be recreated"
        NoteKind.SECRET -> "Secret files"
        NoteKind.JUNCTION -> "Junctions to another folder"
        NoteKind.GIT_ELSEWHERE -> "Git data is in another folder. Git will not work there on the new computer"
        NoteKind.SPECIAL -> "Not regular files"
        NoteKind.UNREADABLE -> "Cannot be opened"
        NoteKind.GIT_FAILED -> "Git cannot read this repository"
    }

    override val stayingTitle = "Will NOT be packed"
    override val failedTitle = "COULD NOT BE PACKED"
    override val outside = "Not in a project"
    override val projects = "Projects"
    override val extras = "Other files and folders"
    override val notProject = "not a project"
    override val secrets = "Secret files"
    override val keyOnly = "key, pick one by one"
    override val limits =
        "Databases in Docker, SSH keys and other files outside projects are never packed. Run devhaul check to see what else you have."
    override val secretHint = "To pack them, add --with-secrets or --secret <file or project>."
    override fun more(count: Int) = "and $count more"

    override val pickTitle = "Choose what to pack"
    override fun pickKeys(arrows: String?) = "${arrows ?: "Up/Down"} move   Space select   A all"
    override val pickEndKeys = "Enter continue   Esc cancel"
    override val pickSecret = "secret file"
    override val pickKey = "key"
    override val pickNothing = "Select at least one project"
    override fun pickCount(projects: Int, allProjects: Int, secrets: Int, allSecrets: Int, extras: Int, size: String) =
        "Selected: $projects of ${count(allProjects, "project")}, $secrets of ${count(allSecrets, "secret file")}${if (extras > 0) ", ${count(extras, "other item")}" else ""}, $size"

    override val checkingProjects = "Looking at your projects"
    override val amountTitle = "How much do you want to take?"
    override fun amount(amount: Amount) = when (amount) {
        Amount.SAFE -> "Play it safe"
        Amount.LIGHT -> "Travel light"
        Amount.ALL -> "Take everything"
    }

    override fun amountHelp(amount: Amount, days: Long) = when (amount) {
        Amount.SAFE -> "Leaves only projects that are on a remote, that you have not worked on for $days days, and that do not look needed."
        Amount.LIGHT -> "Also leaves projects without Git that look unneeded: almost no code, or a short try untouched for $days days. They exist only on this computer."
        Amount.ALL -> "Leaves nothing."
    }

    override fun amountSize(projects: Int, size: String) = "${count(projects, "project")}, $size"
    override fun taking(projects: Int) = "Taking ($projects)"
    override fun leaving(projects: Int) = "Leaving ($projects)"
    override fun secretsLater(count: Int) = "You choose ${count(count, "secret file")} on the next screen"
    override fun moveKeys(arrows: String?) = "${arrows ?: "Up/Down"} move"
    override fun turnKeys(arrows: String?) = "${arrows ?: "Left/Right"} scroll projects"
    override fun lossCount(count: Int) = "$count of the projects left behind could be lost if you wipe this computer"
    override val reasonsKey = "R reasons"
    override val reasonsTitle = "Why each project looks needed or not"
    override val backKey = "Esc back"
    override fun scrollKeys(arrows: String?) = "${arrows ?: "Up/Down"} scroll"
    override fun place(place: Whereabouts) = when (place) {
        Whereabouts.ONLY_HERE -> "no remote"
        Whereabouts.PARTLY_HERE -> "differs from remote"
        Whereabouts.UNKNOWN -> "not checked"
        Whereabouts.ON_REMOTE -> "on remote"
    }

    override fun lastCommit(days: Long) = "committed ${ago(days)}"
    override fun lastChange(days: Long) = "edited ${ago(days)}"
    private fun ago(days: Long) = if (days == 0L) "today" else "${count(days.toInt(), "day")} ago"
    override val neverWorked = "no date"
    override fun mark(mark: Mark) = when (mark) {
        Mark.NEEDED -> "looks needed"
        Mark.UNSURE -> "not sure"
        Mark.UNNEEDED -> "looks unneeded"
    }

    override fun linesOfCode(lines: Int) = "${"%,d".format(Locale.ROOT, lines)} ${if (lines == 1) "line" else "lines"}"
    override fun daysWorked(days: Int) = "${count(days, "day")} of work"
    override val hasDeployment = "deployment settings"
    override val hasSettings = "secret settings"
    override fun leftBehind(place: Whereabouts) = when (place) {
        Whereabouts.ONLY_HERE -> "You leave these. They exist ONLY ON THIS COMPUTER"
        Whereabouts.PARTLY_HERE -> "You leave these. Part of them exists ONLY ON THIS COMPUTER"
        Whereabouts.UNKNOWN -> "You leave these. Could not check if they exist elsewhere"
        Whereabouts.ON_REMOTE -> "You leave these. On the remote as of your last fetch or push"
    }

    override fun approveLoss(count: Int) =
        "Leave ${if (count == 1) "a project" else "$count projects"} that you may lose when this computer is wiped? Enter goes back to the list. [y/N]"
    override fun approveLeaving(count: Int) = "Leave ${if (count == 1) "this project" else "these $count projects"}? n goes back to the list. [Y/n]"

    override val preview = "This is a preview. Nothing was written. To pack, run it without --preview. Outside a terminal, also add --to <folder or USB drive>. If the new computer is on the same network, devhaul send needs no file."
    override fun unknownSecret(name: String) = "No secret file to pack at: $name. Keys must be named one by one."
    override fun confirmSecrets(count: Int) = "Pack ${if (count == 1) "this secret file" else "these $count secret files"}? [y/N] "
    override val confirmNeeded = "--with-secrets needs your confirmation. Run it in a terminal, or add --yes."
    override val cancelled = "Cancelled. Nothing was written."

    override val askFolder = "Where should the file be saved? Type a folder or USB drive, or press Enter to cancel."
    override val noFolder = "There is no such folder."
    override fun password(minimum: Int) = "Choose a password ($minimum or more characters, not shown as you type): "
    override val passwordAgain = "Same password again: "
    override val passwordMismatch = "The passwords do not match."
    override fun passwordTooShort(minimum: Int) =
        "The password must have at least $minimum characters. Several random words work well."
    override val passwordUnreadable = "Cannot read the password. Use only English letters, digits and symbols."
    override val tryAgain = "Try again, or press Enter to cancel."
    override val nothingWritten = "Nothing was written."

    override fun packing(project: String) = "Packing $project"
    override val verifying = "Reading the bundle back to check it"
    override fun done(path: String, files: Int, size: String) = "Packed and checked ${count(files, "file")}: $path ($size)"
    override val keepPassword =
        "Without the password nobody can open it, including you. On the new computer, run devhaul unpack with this file."
    override fun changed(path: String) = "Stopped because this file changed or disappeared while packing: $path. Close programs using it and try again."
    override fun destinationInside(project: String) = "Cannot save the bundle inside $project, which is being packed. Choose another folder."
    override fun failed(reason: String) = "Could not write the bundle. Check free space and permissions: $reason"
    override val verifyFailed = "The bundle did not read back correctly and was removed. The drive may be faulty."

    private fun count(number: Int, noun: String) = if (number == 1) "1 $noun" else "$number ${noun}s"
}

object KoreanPack : PackMessages {
    override val help = "프로젝트를 새 컴퓨터로 옮길 암호화한 파일 하나로 묶는다. 무엇을 묶고 어디에 저장할지 묻는다."
    override val folderHelp = "묶을 폴더. 아래의 Git 저장소와 프로젝트를 모두 묶는다 (기본값: 현재 폴더)"
    override val toHelp = "암호화한 파일을 저장할 폴더나 USB. 없으면 묻는다"
    override val previewHelp = "무엇을 묶을지만 보여 준다. 아무것도 쓰지 않는다"
    override val withSecretsHelp = ".env 같은 비밀 설정도 모두 묶는다. 키는 들어가지 않는다"
    override val secretHelp = "이 비밀 파일이나 이 프로젝트의 비밀 설정도 묶는다. 여러 번 쓸 수 있다. 키는 하나씩 적어야 한다"
    override val yesHelp = "고르는 목록을 보여 주지 않고, 비밀 설정을 모두 묶기 전에 묻지 않는다"

    override val nothingToPack = "Git 저장소나 프로젝트를 찾지 못했다. 저장소 안의 폴더라면 저장소의 최상위 폴더를 지정한다."
    override fun summary(projects: Int, files: Int, size: String) = "묶을 것: 프로젝트 ${projects}개, 파일 ${files}개, $size"

    override fun note(kind: NoteKind) = when (kind) {
        NoteKind.REGENERATED -> "묶지 않음. 다시 만들 수 있음"
        NoteKind.SECRET -> "묶지 않음. 비밀 파일"
        NoteKind.JUNCTION -> "묶지 않음. 다른 폴더로 이어지는 정션"
        NoteKind.GIT_ELSEWHERE -> "묶지만 Git 정보가 다른 폴더에 있어, 새 컴퓨터에서는 여기서 Git 을 쓸 수 없음"
        NoteKind.SPECIAL -> "묶지 않음. 일반 파일이 아님"
        NoteKind.UNREADABLE -> "묶지 못함. 열 수 없음"
        NoteKind.GIT_FAILED -> "묶지 못함. git 으로 이 저장소를 읽을 수 없음"
    }

    override fun reason(kind: NoteKind) = when (kind) {
        NoteKind.REGENERATED -> "다시 만들 수 있음"
        NoteKind.SECRET -> "비밀 파일"
        NoteKind.JUNCTION -> "다른 폴더로 이어지는 정션"
        NoteKind.GIT_ELSEWHERE -> "Git 정보가 다른 폴더에 있어, 새 컴퓨터에서는 여기서 Git 을 쓸 수 없음"
        NoteKind.SPECIAL -> "일반 파일이 아님"
        NoteKind.UNREADABLE -> "열 수 없음"
        NoteKind.GIT_FAILED -> "git 으로 이 저장소를 읽을 수 없음"
    }

    override val stayingTitle = "묶지 않는 것"
    override val failedTitle = "묶지 못하는 것"
    override val outside = "프로젝트에 들어 있지 않음"
    override val projects = "프로젝트"
    override val extras = "프로젝트가 아닌 것"
    override val notProject = "프로젝트 아님"
    override val secrets = "비밀 파일"
    override val keyOnly = "키. 하나씩 골라야 함"
    override val limits =
        "Docker 의 DB 와 SSH 키처럼 프로젝트 밖에 있는 것은 묶지 않는다. 더 있는지는 devhaul check 로 확인한다."
    override val secretHint = "묶으려면 --with-secrets 나 --secret <파일 또는 프로젝트> 를 붙인다."
    override fun more(count: Int) = "그 밖에 ${count}개"

    override val pickTitle = "묶을 것을 고른다"
    override fun pickKeys(arrows: String?) = "${arrows ?: "위아래 화살표"} 이동   스페이스 고르기   A 전체"
    override val pickEndKeys = "Enter 계속   Esc 취소"
    override val pickSecret = "비밀 파일"
    override val pickKey = "키"
    override val pickNothing = "프로젝트를 하나 이상 고른다"
    override fun pickCount(projects: Int, allProjects: Int, secrets: Int, allSecrets: Int, extras: Int, size: String) =
        "고른 것: 프로젝트 ${allProjects}개 중 ${projects}개, 비밀 파일 ${allSecrets}개 중 ${secrets}개${if (extras > 0) ", 그 밖에 ${extras}개" else ""}, $size"

    override val checkingProjects = "프로젝트를 살펴보는 중"
    override val amountTitle = "얼마나 가져갈까?"
    override fun amount(amount: Amount) = when (amount) {
        Amount.SAFE -> "안전하게"
        Amount.LIGHT -> "가볍게"
        Amount.ALL -> "전부"
    }

    override fun amountHelp(amount: Amount, days: Long) = when (amount) {
        Amount.SAFE -> "원격에 다 있고 ${days}일 넘게 작업하지 않은 것만 두고 간다. 필요해 보이면 가져간다."
        Amount.LIGHT -> "Git 에 없고 필요 없어 보이는 것도 두고 간다. 코드가 거의 없거나, 잠깐 만들고 ${days}일 넘게 그대로인 것이다. 이 컴퓨터에만 있다."
        Amount.ALL -> "아무것도 두고 가지 않는다."
    }

    override fun amountSize(projects: Int, size: String) = "프로젝트 ${projects}개, $size"
    override fun taking(projects: Int) = "가져감 ($projects)"
    override fun leaving(projects: Int) = "두고 감 ($projects)"
    override fun secretsLater(count: Int) = "비밀 파일 ${count}개는 다음 화면에서 고른다"
    override fun moveKeys(arrows: String?) = "${arrows ?: "위아래 화살표"} 이동"
    override fun turnKeys(arrows: String?) = "${arrows ?: "좌우 화살표"} 목록 넘기기"
    override fun lossCount(count: Int) = "두고 가는 것 중 ${count}개는 이 컴퓨터를 지우면 잃을 수 있다"
    override val reasonsKey = "R 이유 보기"
    override val reasonsTitle = "필요해 보이는지 짐작한 이유"
    override val backKey = "Esc 돌아가기"
    override fun scrollKeys(arrows: String?) = "${arrows ?: "위아래 화살표"} 넘기기"
    override fun place(place: Whereabouts) = when (place) {
        Whereabouts.ONLY_HERE -> "원격 없음"
        Whereabouts.PARTLY_HERE -> "원격과 다름"
        Whereabouts.UNKNOWN -> "확인 못 함"
        Whereabouts.ON_REMOTE -> "원격 있음"
    }

    override fun lastCommit(days: Long) = "${ago(days)} 커밋"
    override fun lastChange(days: Long) = "${ago(days)} 수정"
    private fun ago(days: Long) = if (days == 0L) "오늘" else "${days}일 전"
    override val neverWorked = "날짜 모름"
    override fun mark(mark: Mark) = when (mark) {
        Mark.NEEDED -> "필요해 보임"
        Mark.UNSURE -> "잘 모르겠음"
        Mark.UNNEEDED -> "필요 없어 보임"
    }

    override fun linesOfCode(lines: Int) = "${"%,d".format(Locale.ROOT, lines)}줄"
    override fun daysWorked(days: Int) = "${days}일 작업"
    override val hasDeployment = "배포 설정"
    override val hasSettings = "비밀 설정"
    override fun leftBehind(place: Whereabouts) = when (place) {
        Whereabouts.ONLY_HERE -> "두고 가는 프로젝트. 이 컴퓨터에만 있음"
        Whereabouts.PARTLY_HERE -> "두고 가는 프로젝트. 일부가 이 컴퓨터에만 있음"
        Whereabouts.UNKNOWN -> "두고 가는 프로젝트. 다른 곳에도 있는지 확인하지 못함"
        Whereabouts.ON_REMOTE -> "두고 가는 프로젝트. 마지막 fetch 또는 push 기준으로 원격에 있음"
    }

    override fun approveLoss(count: Int) = "이 컴퓨터를 지우면 잃을 수 있는 프로젝트 ${count}개를 두고 갈까? 그냥 Enter 를 누르면 목록으로 돌아간다. [y/N]"
    override fun approveLeaving(count: Int) = "프로젝트 ${count}개를 두고 갈까? n 을 누르면 목록으로 돌아간다. [Y/n]"

    override val preview = "미리보기이다. 아무것도 쓰지 않았다. 묶으려면 --preview 없이 실행한다. 터미널이 아니면 --to <폴더나 USB> 도 붙인다. 새 컴퓨터가 같은 네트워크에 있으면 devhaul send 로 바로 보낼 수 있다."
    override fun unknownSecret(name: String) = "묶을 비밀 파일이 없는 위치: $name. 키는 파일을 하나씩 적어야 한다."
    override fun confirmSecrets(count: Int) = "이 비밀 파일 ${count}개를 묶을까? [y/N] "
    override val confirmNeeded = "--with-secrets 는 확인이 필요하다. 터미널에서 실행하거나 --yes 를 붙인다."
    override val cancelled = "취소했다. 아무것도 쓰지 않았다."

    override val askFolder = "어디에 저장할까? 폴더나 USB 를 적는다. 그만두려면 그냥 Enter 를 누른다."
    override val noFolder = "그런 폴더가 없다."
    override fun password(minimum: Int) = "비밀번호를 정한다 (${minimum}자 이상, 입력해도 보이지 않음): "
    override val passwordAgain = "같은 비밀번호를 한 번 더: "
    override val passwordMismatch = "두 비밀번호가 다르다."
    override fun passwordTooShort(minimum: Int) = "비밀번호는 ${minimum}자 이상이어야 한다. 아무 단어나 여러 개 이으면 좋다."
    override val passwordUnreadable = "비밀번호를 읽을 수 없다. 영문자, 숫자, 기호만 쓴다."
    override val tryAgain = "다시 입력한다. 그만두려면 그냥 Enter 를 누른다."
    override val nothingWritten = "아무것도 쓰지 않았다."

    override fun packing(project: String) = "묶는 중: $project"
    override val verifying = "묶음을 다시 읽어 확인하는 중"
    override fun done(path: String, files: Int, size: String) = "파일 ${files}개를 묶고 확인했다: $path ($size)"
    override val keepPassword =
        "비밀번호를 잊으면 아무도 열 수 없다. 새 컴퓨터에서는 이 파일로 devhaul unpack 을 실행한다."
    override fun changed(path: String) = "묶는 동안 바뀌거나 사라진 파일이 있어 멈췄다: $path. 사용 중인 프로그램을 끄고 다시 실행한다."
    override fun destinationInside(project: String) = "묶을 프로젝트 안에는 저장할 수 없다: $project. 다른 폴더를 고른다."
    override fun failed(reason: String) = "묶음을 쓰지 못했다. 남은 용량과 권한을 확인한다: $reason"
    override val verifyFailed = "묶음을 다시 읽은 결과가 달라 지웠다. 저장 장치에 문제가 있을 수 있다."
}

/** 그렇게 본 이유. 잰 것만 짧게 적음 */
internal fun PackMessages.reasonList(project: ProjectStatus, now: Instant): List<String> {
    val evidence = project.evidence ?: return listOf(place(project.place), worked(project, now))
    return listOfNotNull(
        place(project.place),
        worked(project, now),
        linesOfCode(evidence.lines),
        daysWorked(evidence.days).takeIf { evidence.days > 0 },
        "README".takeIf { evidence.readme },
        hasDeployment.takeIf { evidence.deployment },
        hasSettings.takeIf { evidence.settings },
    )
}

/** 마지막으로 작업한 날. 저장소는 커밋, 아니면 파일의 수정 시각 기준 */
private fun PackMessages.worked(project: ProjectStatus, now: Instant): String {
    val last = project.lastWorked ?: return neverWorked
    fun date(time: Instant) = LocalDate.ofInstant(time, ZoneId.systemDefault())
    val days = ChronoUnit.DAYS.between(date(last), date(now)).coerceAtLeast(0)
    return if (project.repository) lastCommit(days) else lastChange(days)
}
