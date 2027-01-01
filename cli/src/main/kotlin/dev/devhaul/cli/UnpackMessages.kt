package dev.devhaul.cli

import dev.devhaul.core.pack.NoteKind
import dev.devhaul.core.pack.RestoreProblemKind

/** unpack 명령의 문장. */
interface UnpackMessages {
    val help: String
    val bundleHelp: String
    val toHelp: String
    val previewHelp: String
    val yesHelp: String

    val password: String
    val verifying: String
    val wrongPassword: String
    val tryAgain: String
    val damaged: String
    val newer: String

    val projects: String
    val extras: String
    fun contents(projects: Int, files: Int, size: String): String

    /** 왜 없는지. 묶음에 없다는 말은 제목에 있다 */
    fun note(kind: NoteKind): String
    val absentTitle: String
    val lostTitle: String
    val preview: String
    fun plan(projects: Int, files: Int, size: String, target: String): String
    fun problem(kind: RestoreProblemKind): String
    fun askFolder(default: String): String
    val badFolder: String
    val nothingToRestore: String
    val confirm: String
    val confirmNeeded: String
    val cancelled: String

    val restoring: String
    val adjusting: String
    fun done(projects: Int, files: Int, target: String): String
    fun lineEndings(files: Int): String
    val missingSecrets: String
    val next: String
    fun notEnoughSpace(needed: String, available: String): String
    fun failed(reason: String): String
}

object EnglishUnpack : UnpackMessages {
    override val help = "Check a bundle made by pack and restore it. Shows what is inside and asks where to restore it."
    override val bundleHelp = "Bundle file (.haul) made by devhaul pack"
    override val toHelp = "Folder to restore the projects into. Projects that already exist there are left untouched. Asks if left out"
    override val previewHelp = "Only show what is inside. Writes nothing"
    override val yesHelp = "Do not ask before writing"

    override val password = "Password of the bundle: "
    override val verifying = "Checking the whole bundle"
    override val wrongPassword = "Wrong password, or the start of the bundle is damaged. Nothing was written."
    override val tryAgain = "Try again, or press Enter to cancel."
    override val damaged = "The bundle is damaged or incomplete. Nothing was restored. Copy it again from the old computer."
    override val newer = "This bundle was made by a newer devhaul. Update devhaul and try again. Nothing was written."

    override val projects = "Projects"
    override val extras = "Other files and folders"
    override fun contents(projects: Int, files: Int, size: String) =
        "The bundle is intact: ${count(projects, "project")}, ${count(files, "file")}, $size"

    override fun note(kind: NoteKind) = when (kind) {
        NoteKind.REGENERATED -> "Can be recreated"
        NoteKind.SECRET -> "Secret files"
        NoteKind.JUNCTION -> "Junctions to another folder"
        NoteKind.GIT_ELSEWHERE -> "Git will not work there, because its Git data was in another folder"
        NoteKind.SPECIAL -> "Not regular files"
        NoteKind.UNREADABLE -> "Could not be opened on the old computer"
        NoteKind.GIT_FAILED -> "Git could not read this repository"
    }

    override val absentTitle = "Not in the bundle"
    override val lostTitle = "MISSING from the bundle"

    override val preview = "Nothing was written. To restore, run it without --preview. Outside a terminal, also add --to <folder>."
    override fun plan(projects: Int, files: Int, size: String, target: String) =
        "To restore into $target: ${count(projects, "project")}, ${count(files, "file")}, $size"

    override fun problem(kind: RestoreProblemKind) = when (kind) {
        RestoreProblemKind.EXISTS -> "Skipped, already exists. Nothing in it is changed"
        RestoreProblemKind.LEFTOVER -> "Skipped, an interrupted restore left <name>.devhaul-part there. Delete that folder and try again"
        RestoreProblemKind.NAME -> "Skipped, Windows does not allow this name"
        RestoreProblemKind.CASE -> "Skipped, the name differs from another one only in upper and lower case"
        RestoreProblemKind.LINK -> "Link not created. It points outside its project, or creating links is not allowed here"
        RestoreProblemKind.GIT_SETTINGS -> "Files restored, but the Git settings could not be adjusted to this system. Is git installed?"
    }

    override fun askFolder(default: String) = "Folder to restore into [$default]: "
    override val badFolder = "This is not a folder name. Please type it again."
    override val nothingToRestore = "There is nothing to restore here. Nothing was written."
    override val confirm = "Restore? [y/N] "
    override val confirmNeeded = "Restoring needs your confirmation. Run it in a terminal, or add --yes."
    override val cancelled = "Cancelled. Nothing was written."

    override val restoring = "Restoring"
    override val adjusting = "Adjusting the repositories to this system"
    override fun done(projects: Int, files: Int, target: String) =
        "Restored and checked ${count(projects, "project")}, ${count(files, "file")}: $target"

    override fun lineEndings(files: Int) = "Changed Windows line endings back to the committed ones in ${count(files, "file")}. Your edits were not touched."
    override val missingSecrets = "Secret files you still have to bring over or create"
    override val next = "Before you erase the old computer, run devhaul verify here to see whether the projects build and start."
    override fun notEnoughSpace(needed: String, available: String) = "Not enough space: needs $needed, $available free. Nothing was written."
    override fun failed(reason: String) = "Could not write the files. Unfinished projects were removed: $reason"

    private fun count(number: Int, noun: String) = if (number == 1) "1 $noun" else "$number ${noun}s"
}

object KoreanUnpack : UnpackMessages {
    override val help = "pack 으로 만든 묶음을 확인하고 복원한다. 무엇이 들어 있는지 보여 주고 어디에 복원할지 묻는다."
    override val bundleHelp = "devhaul pack 으로 만든 묶음 파일 (.haul)"
    override val toHelp = "프로젝트를 복원할 폴더. 이미 있는 프로젝트는 건드리지 않는다. 없으면 묻는다"
    override val previewHelp = "무엇이 들어 있는지만 보여 준다. 아무것도 쓰지 않는다"
    override val yesHelp = "쓰기 전에 묻지 않는다"

    override val password = "묶음의 비밀번호: "
    override val verifying = "묶음 전체를 확인하는 중"
    override val wrongPassword = "비밀번호가 틀렸거나 묶음의 앞부분이 손상됐다. 아무것도 쓰지 않았다."
    override val tryAgain = "다시 입력한다. 그만두려면 그냥 Enter 를 누른다."
    override val damaged = "묶음이 손상됐거나 끝까지 복사되지 않았다. 아무것도 복원하지 않았다. 옛 컴퓨터에서 다시 복사한다."
    override val newer = "더 새로운 devhaul 로 만든 묶음이다. devhaul 을 새 버전으로 바꾸고 다시 실행한다. 아무것도 쓰지 않았다."

    override val projects = "프로젝트"
    override val extras = "프로젝트가 아닌 것"
    override fun contents(projects: Int, files: Int, size: String) = "묶음에 이상이 없다: 프로젝트 ${projects}개, 파일 ${files}개, $size"

    override fun note(kind: NoteKind) = when (kind) {
        NoteKind.REGENERATED -> "다시 만들 수 있음"
        NoteKind.SECRET -> "비밀 파일"
        NoteKind.JUNCTION -> "다른 폴더로 이어지는 정션"
        NoteKind.GIT_ELSEWHERE -> "Git 정보가 다른 폴더에 있었으므로 여기서 Git 을 쓸 수 없음"
        NoteKind.SPECIAL -> "일반 파일이 아님"
        NoteKind.UNREADABLE -> "옛 컴퓨터에서 열 수 없었음"
        NoteKind.GIT_FAILED -> "git 으로 이 저장소를 읽을 수 없었음"
    }

    override val absentTitle = "묶음에 없는 것"
    override val lostTitle = "묶음에 담지 못한 것"

    override val preview = "아무것도 쓰지 않았다. 복원하려면 --preview 없이 실행한다. 터미널이 아니면 --to <폴더> 도 붙인다."
    override fun plan(projects: Int, files: Int, size: String, target: String) = "$target 에 복원할 것: 프로젝트 ${projects}개, 파일 ${files}개, $size"

    override fun problem(kind: RestoreProblemKind) = when (kind) {
        RestoreProblemKind.EXISTS -> "건너뜀. 이미 있음. 안의 파일은 바꾸지 않음"
        RestoreProblemKind.LEFTOVER -> "건너뜀. 중단된 복원이 남긴 <이름>.devhaul-part 폴더가 있음. 그 폴더를 지우고 다시 실행한다"
        RestoreProblemKind.NAME -> "건너뜀. Windows 에서 쓸 수 없는 이름"
        RestoreProblemKind.CASE -> "건너뜀. 다른 이름과 대소문자만 다름"
        RestoreProblemKind.LINK -> "링크를 만들지 못함. 프로젝트 밖을 가리키거나 여기서 링크를 만들 권한이 없음"
        RestoreProblemKind.GIT_SETTINGS -> "파일은 복원했지만 Git 설정을 이 운영체제에 맞추지 못함. git 이 설치되어 있는지 확인한다"
    }

    override fun askFolder(default: String) = "복원할 폴더 [$default]: "
    override val badFolder = "폴더 이름으로 쓸 수 없다. 다시 입력한다."
    override val nothingToRestore = "여기에 복원할 것이 없다. 아무것도 쓰지 않았다."
    override val confirm = "복원할까? [y/N] "
    override val confirmNeeded = "복원하려면 확인이 필요하다. 터미널에서 실행하거나 --yes 를 붙인다."
    override val cancelled = "취소했다. 아무것도 쓰지 않았다."

    override val restoring = "복원하는 중"
    override val adjusting = "저장소를 이 운영체제에 맞추는 중"
    override fun done(projects: Int, files: Int, target: String) = "프로젝트 ${projects}개, 파일 ${files}개를 복원하고 확인했다: $target"
    override fun lineEndings(files: Int) = "파일 ${files}개의 Windows 줄바꿈을 커밋된 줄바꿈으로 되돌렸다. 직접 고친 파일은 건드리지 않았다."
    override val missingSecrets = "따로 가져오거나 새로 만들어야 하는 비밀 파일"
    override val next = "옛 컴퓨터를 지우기 전에 여기서 devhaul verify 를 실행해 빌드와 기동이 되는지 확인한다."
    override fun notEnoughSpace(needed: String, available: String) = "용량이 부족하다. 필요한 용량 $needed, 남은 용량 $available. 아무것도 쓰지 않았다."
    override fun failed(reason: String) = "파일을 쓰지 못했다. 만들던 프로젝트는 지웠다: $reason"
}
