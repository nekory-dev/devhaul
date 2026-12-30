package dev.devhaul.cli

import dev.devhaul.core.tools.InstallProblemKind
import dev.devhaul.core.tools.Tool
import dev.devhaul.core.tools.ToolState
import dev.devhaul.core.tools.VersionNeed

/** 필요한 도구에 관한 문장. */
interface ToolMessages {
    val help: String
    val folderHelp: String
    val title: String
    val noProjects: String
    val noRequirements: String
    val limits: String

    fun label(state: ToolState): String
    fun describe(tool: Tool, version: VersionNeed): String

    val installHelp: String
    val yesHelp: String
    val installHint: String
    val noPackageManager: String
    fun problem(kind: InstallProblemKind): String
    fun toInstall(tools: String): String
    val confirm: String
    val confirmNeeded: String
    val cancelled: String
    fun failed(command: String, exitCode: Int?): String
    val newTerminal: String
}

internal fun toolName(tool: Tool) = when (tool) {
    Tool.JDK -> "JDK"
    Tool.NODE -> "Node.js"
}

object EnglishTools : ToolMessages {
    override val help = "Show which JDK and Node.js versions your projects need and whether they are installed. Installs nothing."
    override val folderHelp = "Folder to look in. Finds all Git repositories and projects under it (default: current folder)"
    override val title = "Tools your projects need"
    override val noProjects = "No Git repository or project found."
    override val noRequirements = "No project needs a JDK or Node.js."
    override val limits =
        "Versions are read from build files without running them. Installed tools are searched in PATH and common folders. Other tools, such as Docker or Python, are not checked."

    override fun label(state: ToolState) = when (state) {
        ToolState.MISSING -> "MISSING"
        ToolState.AUTOMATIC -> "GRADLE GETS IT"
        ToolState.INSTALLED -> "OK"
    }

    override fun describe(tool: Tool, version: VersionNeed) = when (version) {
        VersionNeed.Unknown -> "${toolName(tool)} (version not stated)"
        is VersionNeed.Exactly -> "${toolName(tool)} ${version.major}"
        is VersionNeed.AtLeast -> "${toolName(tool)} ${version.major} or newer"
        is VersionNeed.Range -> "${toolName(tool)} ${printable(version.text)}"
    }

    override val installHelp = "Install the missing tools with winget, apt or Homebrew, after showing the commands and asking you"
    override val yesHelp = "Do not ask before installing"
    override val installHint = "To install the missing tools, run devhaul tools --install in the folder of your projects."
    override val noPackageManager = "Cannot install here. This needs winget on Windows, Homebrew on macOS, or apt on Ubuntu and Debian."

    override fun problem(kind: InstallProblemKind) = when (kind) {
        InstallProblemKind.NOT_OFFERED -> "cannot be installed, this version is not offered here. On Linux, run apt-get update and try again"
        InstallProblemKind.OTHER_NODE ->
            "not installed, because it would replace the Node.js you have or need elsewhere. Use a version manager such as nvm or fnm"
    }

    override fun toInstall(tools: String) = "To install: $tools. These commands will run:"
    override val confirm = "Install? [y/N] "
    override val confirmNeeded = "Installing needs your confirmation. Run it in a terminal, or add --yes."
    override val cancelled = "Nothing was installed."
    override fun failed(command: String, exitCode: Int?) =
        "This command failed${exitCode?.let { " with code $it" }.orEmpty()}, and the ones after it did not run: $command"

    override val newTerminal = "Open a new terminal before you use newly installed tools."
}

object KoreanTools : ToolMessages {
    override val help = "프로젝트에 필요한 JDK 와 Node.js 버전이 이 컴퓨터에 있는지 보여 준다. 아무것도 설치하지 않는다."
    override val folderHelp = "조사할 폴더. 아래의 Git 저장소와 프로젝트를 모두 찾는다 (기본값: 현재 폴더)"
    override val title = "프로젝트에 필요한 도구"
    override val noProjects = "Git 저장소나 프로젝트를 찾지 못했다."
    override val noRequirements = "JDK 나 Node.js 가 필요한 프로젝트가 없다."
    override val limits =
        "버전은 빌드 파일을 실행하지 않고 읽기만 해서 찾는다. 설치된 도구는 PATH 와 흔한 폴더에서 찾는다. Docker, Python 등 다른 도구는 아직 확인하지 않는다."

    override fun label(state: ToolState) = when (state) {
        ToolState.MISSING -> "없음"
        ToolState.AUTOMATIC -> "Gradle 이 받음"
        ToolState.INSTALLED -> "있음"
    }

    override fun describe(tool: Tool, version: VersionNeed) = when (version) {
        VersionNeed.Unknown -> "${toolName(tool)} (버전이 적혀 있지 않음)"
        is VersionNeed.Exactly -> "${toolName(tool)} ${version.major}"
        is VersionNeed.AtLeast -> "${toolName(tool)} ${version.major} 이상"
        is VersionNeed.Range -> "${toolName(tool)} ${printable(version.text)}"
    }

    override val installHelp = "없는 도구를 winget, apt, Homebrew 로 설치한다. 실행할 명령을 보여 주고 먼저 묻는다"
    override val yesHelp = "설치하기 전에 묻지 않는다"
    override val installHint = "없는 도구를 설치하려면 프로젝트가 있는 폴더에서 devhaul tools --install 을 실행한다."
    override val noPackageManager = "여기서는 설치할 수 없다. Windows 의 winget, macOS 의 Homebrew, Ubuntu 와 Debian 의 apt 가 필요하다."

    override fun problem(kind: InstallProblemKind) = when (kind) {
        InstallProblemKind.NOT_OFFERED -> "설치할 수 없음. 여기서는 이 버전을 제공하지 않음. Linux 이면 apt-get update 를 실행하고 다시 해 본다"
        InstallProblemKind.OTHER_NODE -> "설치하지 않음. 이미 있거나 다른 프로젝트에 필요한 Node.js 가 바뀜. nvm 이나 fnm 같은 버전 관리 도구를 쓴다"
    }

    override fun toInstall(tools: String) = "설치할 것: $tools. 아래 명령을 실행한다."
    override val confirm = "설치할까? [y/N] "
    override val confirmNeeded = "설치하려면 확인이 필요하다. 터미널에서 실행하거나 --yes 를 붙인다."
    override val cancelled = "아무것도 설치하지 않았다."
    override fun failed(command: String, exitCode: Int?) =
        "명령이 실패해${exitCode?.let { " (코드 $it)" }.orEmpty()} 뒤의 명령은 실행하지 않았다: $command"

    override val newTerminal = "새로 설치한 도구는 터미널을 새로 열고 쓴다."
}
