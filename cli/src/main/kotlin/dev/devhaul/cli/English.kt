package dev.devhaul.cli

import dev.devhaul.core.check.FailureReason
import dev.devhaul.core.check.Problem
import dev.devhaul.core.check.Severity

object English : Messages {
    override val pack = EnglishPack
    override val unpack = EnglishUnpack
    override val tools = EnglishTools
    override val verify = EnglishVerify
    override val transfer = EnglishTransfer
    override val appHelp = "Move your development environment to another computer safely. (work in progress)"
    override val installed = """
        devhaul is installed.

          devhaul check      Find what you would lose if you gave up this computer now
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

    override fun losses(count: Int, repositories: Int) =
        "You would lose ${count(count, "thing")} if you gave up this computer now " +
            "(checked ${count(repositories, "repository", "repositories")})"

    override fun failures(count: Int) = "${count(count, "check")} failed. Please check by hand."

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

    override fun describe(problem: Problem) = when (problem) {
        Problem.ProjectWithoutGit -> "project is not in a Git repository"
        is Problem.NoRemote -> "no remote repository (${count(problem.commits, "commit")})"
        is Problem.Unpushed -> {
            val places = problem.commits.branches + if (problem.commits.detachedHead) listOf("no branch") else emptyList()
            "${count(problem.commits.count, "unpushed commit")} (${places.joinToString()})"
        }
        is Problem.Uncommitted ->
            "uncommitted changes (${problem.changes.modified} modified, ${problem.changes.untracked} untracked)"
        is Problem.Stash -> count(problem.count, "stash", "stashes")
        Problem.FolderRemote -> "the remote is a folder. If it is on this computer, you lose it too"
        Problem.SecretSetting -> "settings file not in Git"
        Problem.SecretKey -> "key file not in Git"
        Problem.Keystore -> "keystore not in Git. If it signs an app, losing it means you can no longer update that app"
        is Problem.IgnoredFiles -> "ignored by Git: ${shorten(problem.entries) { "and $it more" }}. Keep what you cannot recreate"
        is Problem.LocalDatabase -> {
            val state = if (problem.running) "running" else "stopped"
            "${problem.database} data ($state, ${place(problem)}). Move it with a dump, not by copying files"
        }
        is Problem.DockerVolume -> {
            val user = if (problem.containers.isEmpty()) "not used by any container" else "used by ${problem.containers.joinToString()}"
            "Docker volume ($user)"
        }
        is Problem.UnnamedVolumes -> count(problem.count, "unnamed volume")
        is Problem.CheckFailed -> withDetail(reason(problem.reason), problem.detail)
    }

    override fun places(count: Int) = count(count, "place")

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

internal fun withDetail(message: String, detail: String?) = if (detail.isNullOrBlank()) message else "$message ($detail)"
