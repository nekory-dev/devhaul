package dev.devhaul.cli

/** 업데이트에 관한 문장. */
interface UpdateMessages {
    val help: String
    val yesHelp: String
    fun versions(installed: String, latest: String, notes: String): String
    fun upToDate(version: String): String
    val confirm: String
    val confirmNeeded: String
    val cancelled: String
    fun cannotCheck(cause: String, page: String): String
    fun notOffered(page: String): String

    /** 설치 스크립트로 설치하지 않은 경우 */
    fun installedByHand(page: String): String

    /** Windows 는 새 창에서 이어서 한다 */
    val continuesInWindow: String
    val waitingForExit: String
    val closing: String
    val pressEnter: String
    fun cannotStart(cause: String, page: String): String
}

object EnglishUpdate : UpdateMessages {
    override val help = "Update devhaul to the latest release. Shows the versions and asks first. devhaul looks for a new version only when you run this."
    override val yesHelp = "Do not ask before updating"
    override fun versions(installed: String, latest: String, notes: String) =
        "Installed: $installed\nLatest:    $latest\nChanges:   $notes\n"

    override fun upToDate(version: String) = "devhaul $version is the latest version."
    override val confirm = "Update? [y/N] "
    override val confirmNeeded = "Updating needs your confirmation. Run it in a terminal, or add --yes."
    override val cancelled = "Nothing was changed."
    override fun cannotCheck(cause: String, page: String) = "Could not look up the latest version ($cause). Check your connection, or look here: $page"
    override fun notOffered(page: String) = "The latest release has no file for this computer: $page"
    override fun installedByHand(page: String) =
        "This copy was not installed with the install script, so it was left as it is. Download the new version here: $page"

    override val continuesInWindow = "Windows cannot replace a program while it runs, so the update continues in a new window."
    override val waitingForExit = "Waiting for devhaul to close"
    override val closing = "This window closes by itself in a few seconds."
    override val pressEnter = "The update failed. The old version is still there. Press Enter to close this window"
    override fun cannotStart(cause: String, page: String) = "Could not start the installer ($cause). Nothing was changed. Download the new version here: $page"
}

object KoreanUpdate : UpdateMessages {
    override val help = "devhaul 을 최신 릴리즈로 업데이트한다. 버전을 보여 주고 먼저 묻는다. 새 버전은 이 명령을 실행할 때만 확인한다."
    override val yesHelp = "업데이트하기 전에 묻지 않는다"
    override fun versions(installed: String, latest: String, notes: String) =
        "설치된 버전: $installed\n최신 버전:   $latest\n바뀐 점:     $notes\n"

    override fun upToDate(version: String) = "devhaul $version 은 최신 버전이다."
    override val confirm = "업데이트할까? [y/N] "
    override val confirmNeeded = "업데이트하려면 확인이 필요하다. 터미널에서 실행하거나 --yes 를 붙인다."
    override val cancelled = "아무것도 바꾸지 않았다."
    override fun cannotCheck(cause: String, page: String) = "최신 버전을 알아내지 못했다 ($cause). 인터넷 연결을 확인하거나 여기서 직접 본다: $page"
    override fun notOffered(page: String) = "최신 릴리즈에 이 컴퓨터용 파일이 없다: $page"
    override fun installedByHand(page: String) = "설치 스크립트로 설치한 것이 아니어서 그대로 두었다. 새 버전은 여기서 내려받는다: $page"

    override val continuesInWindow = "Windows 는 실행 중인 프로그램을 바꾸지 못해, 새 창에서 이어서 업데이트한다."
    override val waitingForExit = "devhaul 이 끝나기를 기다리는 중"
    override val closing = "이 창은 몇 초 뒤에 저절로 닫힌다."
    override val pressEnter = "업데이트하지 못했다. 기존 버전은 그대로 있다. Enter 를 누르면 창이 닫힌다"
    override fun cannotStart(cause: String, page: String) = "설치 스크립트를 실행하지 못했다 ($cause). 아무것도 바꾸지 않았다. 새 버전은 여기서 내려받는다: $page"
}
