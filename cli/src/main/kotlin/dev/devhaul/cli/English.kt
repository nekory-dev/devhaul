package dev.devhaul.cli

import dev.devhaul.core.check.CheckProgress
import dev.devhaul.core.check.FailureReason
import dev.devhaul.core.check.FindingKind
import dev.devhaul.core.check.Problem
import dev.devhaul.core.check.Severity

object English : Messages {
    override val pack = EnglishPack
    override val unpack = EnglishUnpack
    override val tools = EnglishTools
    override val verify = EnglishVerify
    override val transfer = EnglishTransfer
    override val update = EnglishUpdate
    override val appHelp = "Move your development environment to another computer safely. (work in progress)"
    override val installed = """
        devhaul is installed.

          devhaul check      Find what you would lose if you gave up this computer now
          devhaul update     Look for a new version and install it after asking
          devhaul --help     Show all commands
          devhaul --version  Show the installed version
    """.trimIndent()
    override val checkHelp = "Find what you would lose if you gave up this computer now. Read-only: nothing is changed."
    override val folderHelp = "Folder to check. Every Git repository and project below it is included (default: current folder)"
    override val jsonHelp = "Print the result as JSON for other programs"
    override val redactHelp = "Hide folder, branch, container and volume names so that you can share the result"
    override val unsupportedSystem = "unsupported operating system"
    override val localeWarning =
        "Warning: your locale is not UTF-8, so names with non-English letters cannot be read. Run this first: export LC_ALL=C.UTF-8"

    override val nothingFound =
        "No Git repository or project found. If this folder is inside a repository, pass the top folder of that repository."

    override fun noLosses(repositories: Int) =
        "Found nothing you would lose in ${count(repositories, "repository", "repositories")}."

    override val losses = "What you would lose if you gave up this computer now"

    override fun checked(repositories: Int) = "checked ${count(repositories, "repository", "repositories")}"

    override fun failures(count: Int) = "Could not check ${count(count, "place")}. Please look there yourself"

    override fun moreCautions(count: Int) = "${count(count, "more place")} to look at yourself. Add --all to see everything"

    override fun more(count: Int) = "and $count more"

    override fun skipped(folders: String) =
        "Skipped app data, temporary files and installed programs: $folders. To check one of them, name that folder."

    override val nextStep = "Next: move your projects with devhaul pack or devhaul send"

    override fun commandWithDashes(command: String) = "Commands have no dashes. Run this: devhaul $command"

    override val allHelp = "Show everything, even when the list is long"

    override fun progress(progress: CheckProgress) = when (val checked = progress.checked) {
        null -> "Looking for projects: ${count(progress.repositories, "repository", "repositories")}"
        else -> "Checking repositories: $checked of ${progress.repositories}"
    }

    override val checkingDocker = "Checking Docker"

    override val limits = listOf(
        "Remotes are compared as of your last fetch or push.",
        "Secret files are found by name only. Their contents are never read.",
        "Not checked yet: secret files outside projects (such as SSH keys), databases outside Docker, " +
            "folders that do not look like projects, bare repositories",
    )
    override val dockerNotFound = "Docker was not checked because the docker command was not found."

    override fun label(severity: Severity) = when (severity) {
        Severity.DANGER -> "DANGER"
        Severity.CAUTION -> "CAUTION"
        Severity.UNKNOWN -> "FAILED"
    }

    override fun group(group: CheckGroup) = when (group) {
        CheckGroup.DANGER -> "Danger"
        CheckGroup.CAUTION -> "Caution"
        CheckGroup.DOCKER -> "Docker"
        CheckGroup.FAILED -> "Not checked"
    }

    override fun groupHelp(group: CheckGroup) = when (group) {
        CheckGroup.DANGER -> "Exists only on this computer. You lose it unless you move it."
        CheckGroup.CAUTION -> "You could lose this. Check whether you need it."
        CheckGroup.DOCKER -> "pack and send do not move databases and volumes. Move the ones you need yourself."
        CheckGroup.FAILED -> "devhaul cannot tell whether these are safe. Look at them yourself."
    }

    override fun projectCount(count: Int) = count(count, "project")
    override fun itemCount(count: Int) = "$count"
    override val detailsKey = "R details"
    override val finishKey = "Enter finish"
    override val seeAgain = "To see everything as text: devhaul check --all"

    override fun title(problem: Problem) = when (problem) {
        Problem.ProjectWithoutGit -> "Not in a Git repository"
        is Problem.NoRemote -> "No remote repository"
        is Problem.Unpushed -> count(problem.commits.count, "unpushed commit")
        is Problem.Uncommitted -> "Uncommitted changes"
        is Problem.Stash -> count(problem.count, "stash", "stashes")
        Problem.FolderRemote -> "The remote is a folder"
        Problem.SecretSetting -> "Settings file not in Git"
        Problem.SecretKey -> "Key file not in Git"
        Problem.Keystore -> "Keystore not in Git"
        is Problem.IgnoredFiles -> "Ignored by Git"
        is Problem.LocalDatabase -> "${problem.database} data"
        is Problem.DockerVolume -> "Docker volume"
        is Problem.UnnamedVolumes -> count(problem.count, "unnamed volume")
        is Problem.CheckFailed -> reason(problem.reason)
    }

    override fun detail(problem: Problem) = when (problem) {
        is Problem.NoRemote -> count(problem.commits, "commit")
        is Problem.Unpushed ->
            (problem.commits.branches + if (problem.commits.detachedHead) listOf("no branch") else emptyList()).joinToString()
        is Problem.Uncommitted -> "${problem.changes.modified} modified, ${problem.changes.untracked} untracked"
        is Problem.IgnoredFiles -> shorten(problem.entries, ::more)
        is Problem.LocalDatabase -> "${if (problem.running) "running" else "stopped"}, ${place(problem)}"
        is Problem.DockerVolume ->
            if (problem.containers.isEmpty()) "not used by any container" else "used by ${problem.containers.joinToString()}"
        is Problem.CheckFailed -> problem.detail.orEmpty()
        is Problem.Stash, is Problem.UnnamedVolumes, Problem.ProjectWithoutGit, Problem.FolderRemote,
        Problem.SecretSetting, Problem.SecretKey, Problem.Keystore,
        -> ""
    }

    override fun advice(kind: FindingKind) = when (kind) {
        FindingKind.KEYSTORE -> "Keystore: if it signs an app, losing it means you can no longer update that app."
        FindingKind.LOCAL_DATABASE -> "Database: move it with a dump, not by copying files."
        FindingKind.IGNORED_FILES -> "Ignored by Git: keep what you cannot recreate."
        FindingKind.FOLDER_REMOTE -> "A remote that is a folder on this computer is lost with it."
        else -> null
    }

    private fun place(database: Problem.LocalDatabase): String {
        val volumes = database.volumes + List(database.unnamedVolumes) { "(unnamed)" }
        return when {
            volumes.isNotEmpty() -> "Docker ${if (volumes.size == 1) "volume" else "volumes"} ${volumes.joinToString()}"
            database.usesFolder -> "mounted folder"
            else -> "only inside the container"
        }
    }

    private fun reason(reason: FailureReason) = when (reason) {
        FailureReason.UNREADABLE -> "could not be opened"
        FailureReason.GIT_NOT_FOUND -> "git could not be run. Check that it is installed and on your PATH"
        FailureReason.GIT_FAILED -> "git could not read this repository"
        FailureReason.DOCKER_REMOTE -> "connected to Docker on another computer, so Docker on this one was not checked"
        FailureReason.DOCKER_TIMEOUT -> "no response. Check Docker and run this again"
        FailureReason.DOCKER_FAILED -> "could not be checked. Start Docker and run this again"
    }

    private fun count(count: Int, one: String, many: String = one + "s") = "$count ${if (count == 1) one else many}"
}

/** 너무 긴 목록은 앞의 몇 개만 보여 준다. 전체는 `--json` 에 있다 */
internal fun shorten(names: List<String>, more: (Int) -> String): String {
    val shown = names.take(MAX_NAMES).joinToString()
    return if (names.size > MAX_NAMES) "$shown ${more(names.size - MAX_NAMES)}" else shown
}

private const val MAX_NAMES = 5
