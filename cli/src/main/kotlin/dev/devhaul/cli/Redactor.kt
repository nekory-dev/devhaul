package dev.devhaul.cli

import dev.devhaul.core.check.Problem
import java.nio.file.Path

/**
 * 결과를 남에게 보여 줄 수 있게 이름을 가린다.
 * - 같은 이름은 항상 같은 번호로 바꿔 관계를 알아볼 수 있게 함
 * - 외부 프로그램의 오류 원문에는 경로와 주소가 섞여 있어 통째로 뺌
 */
internal class Redactor {
    private val names = mutableMapOf<String, String>()
    private val branches = mutableMapOf<String, String>()

    /** [1] 결과 전체에서 폴더, 브랜치, 컨테이너, 볼륨 이름을 가림 */
    fun redact(report: Report): Report {
        val root = Path.of("folder")
        fun path(path: Path): Path =
            if (path == report.root) root
            else report.root.relativize(path).fold(root) { parent, part -> parent.resolve(name(part.toString())) }

        val checkup = report.checkup
        return Report(
            root = root,
            checkup = checkup.copy(
                repositories = checkup.repositories.map(::path),
                projects = checkup.projects.map(::path),
                skipped = checkup.skipped.map(::path),
                findings = checkup.findings.map { it.copy(path = path(it.path), problem = problem(it.problem)) },
            ),
            docker = report.docker.copy(
                findings = report.docker.findings.map { it.copy(name = it.name?.let(::name), problem = problem(it.problem)) },
            ),
        )
    }

    /** [2] 이름이 들어 있는 문제만 바꿈. 종류를 더하면 컴파일러가 여기를 확인하게 한다 */
    private fun problem(problem: Problem): Problem = when (problem) {
        is Problem.Unpushed -> problem.copy(commits = problem.commits.copy(branches = problem.commits.branches.map(::branch)))
        is Problem.LocalDatabase -> problem.copy(volumes = problem.volumes.map(::name))
        is Problem.DockerVolume -> problem.copy(containers = problem.containers.map(::name))
        is Problem.IgnoredFiles -> problem.copy(entries = problem.entries.map(::entry))
        is Problem.CheckFailed -> problem.copy(detail = null)
        is Problem.NoRemote, is Problem.Uncommitted, is Problem.Stash, is Problem.UnnamedVolumes,
        Problem.ProjectWithoutGit, Problem.FolderRemote, Problem.SecretSetting, Problem.SecretKey, Problem.Keystore,
        -> problem
    }

    private fun name(name: String) =
        if (name in COMMON_NAMES) name else names.getOrPut(name) { "name-${names.size + 1}" }

    /** 폴더를 뜻하는 끝의 `/` 는 남긴다 */
    private fun entry(entry: String) = entry.split('/').joinToString("/") { if (it.isEmpty()) it else name(it) }

    private fun branch(name: String) =
        if (name in COMMON_BRANCHES) name else branches.getOrPut(name) { "branch-${branches.size + 1}" }

    private companion object {
        /** 누구나 쓰는 이름이라 가리지 않는다 */
        val COMMON_NAMES = setOf(".env", ".env.local", "src", "main", "test", "resources", "CLAUDE.md", "AGENTS.md", ".claude", ".vscode")
        val COMMON_BRANCHES = setOf("main", "master", "develop")
    }
}
