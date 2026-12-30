package dev.devhaul.cli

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
}

private fun name(tool: Tool) = when (tool) {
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
        VersionNeed.Unknown -> "${name(tool)} (version not stated)"
        is VersionNeed.Exactly -> "${name(tool)} ${version.major}"
        is VersionNeed.AtLeast -> "${name(tool)} ${version.major} or newer"
        is VersionNeed.Range -> "${name(tool)} ${printable(version.text)}"
    }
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
        VersionNeed.Unknown -> "${name(tool)} (버전이 적혀 있지 않음)"
        is VersionNeed.Exactly -> "${name(tool)} ${version.major}"
        is VersionNeed.AtLeast -> "${name(tool)} ${version.major} 이상"
        is VersionNeed.Range -> "${name(tool)} ${printable(version.text)}"
    }
}
