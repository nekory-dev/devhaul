package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import dev.devhaul.core.pack.BundleContents
import dev.devhaul.core.pack.DamagedBundleException
import dev.devhaul.core.pack.NewerBundleException
import dev.devhaul.core.pack.NotEnoughSpaceException
import dev.devhaul.core.pack.NoteKind
import dev.devhaul.core.pack.RestoreFailedException
import dev.devhaul.core.pack.RestorePlan
import dev.devhaul.core.pack.RestoreProblem
import dev.devhaul.core.pack.openBundle
import dev.devhaul.core.pack.planRestore
import dev.devhaul.core.pack.restore
import dev.devhaul.core.tools.ToolState
import dev.devhaul.core.tools.checkTools
import java.nio.file.Path
import kotlin.io.path.pathString

/** 묶음을 열어 보여 주고 복원한다. `unpack` 과 `receive` 가 함께 쓴다. */
internal class BundleRestorer(
    private val command: CliktCommand,
    messages: Messages,
    private val input: UserInput,
    private val system: ToolSystem,
) {
    private val text = messages.unpack
    private val toolText = messages.tools

    /** [1] 묶음 전체를 확인하고 내용을 보여 줌. 비밀번호가 틀리면 [dev.devhaul.core.pack.WrongPasswordException] */
    fun open(bundle: Path, password: String): BundleContents {
        echo(text.verifying, err = true)
        val contents = try {
            openBundle(bundle, password)
        } catch (e: DamagedBundleException) {
            stop(text.damaged)
        } catch (e: NewerBundleException) {
            stop(text.newer)
        }
        echo(render(contents))
        return contents
    }

    /**
     * [2] 계획을 보여 주고 확인받은 뒤 복원
     * - [onRestored]: 파일을 모두 쓴 직후. 도구 설치를 묻기 전
     * - 복원하지 못한 것이 하나라도 있으면 1 로 끝냄
     */
    fun restoreInto(contents: BundleContents, folder: Path, yes: Boolean, onRestored: () -> Unit = {}) {
        val plan = planRestore(contents, folder.toAbsolutePath().normalize())
        echo(render(plan))
        if (plan.projects.isEmpty()) stop(text.nothingToRestore)
        if (!yes && input.line(text.confirm)?.trim()?.lowercase() !in setOf("y", "yes")) stop(text.cancelled)

        echo(text.restoring, err = true)
        val result = try {
            restore(plan) { echo(text.adjusting, err = true) }
        } catch (e: NotEnoughSpaceException) {
            stop(text.notEnoughSpace(formatSize(e.needed), formatSize(e.available)))
        } catch (e: RestoreFailedException) {
            stop(text.failed(e.message ?: e.toString()))
        } catch (e: DamagedBundleException) {
            stop(text.damaged)
        }
        onRestored()
        echo(text.done(plan.projects.size, result.files, plan.target.pathString))
        if (result.lineEndings > 0) echo(text.lineEndings(result.lineEndings))
        if (result.problems.isNotEmpty()) echo(buildString { appendProblems(result.problems) })
        val secrets = contents.notes.filter { it.second == NoteKind.SECRET }.map { it.first }
        if (secrets.isNotEmpty()) echo(buildString { appendGroup(text.missingSecrets, secrets) })
        prepareTools(plan)
        echo(text.next)
        if (plan.problems.isNotEmpty() || result.problems.isNotEmpty()) throw ProgramResult(1)
    }

    /** 복원한 프로젝트에 필요한 도구를 보여 주고, 물어볼 수 있으면 없는 것을 설치한다. 설치하지 않아도 복원은 성공이다 */
    private fun prepareTools(plan: RestorePlan) {
        val projects = plan.projects.map { plan.target.resolve(it.name) }
        val checks = checkTools(projects, system.inspect())
        echo(renderTools(toolText, plan.target, checks))
        if (checks.none { it.state == ToolState.MISSING }) return
        // --yes 는 복원만 허락한 것이다. 설치는 따로 묻는다
        if (input.interactive) ToolInstaller(toolText, system, input) { echo(it) }.install(plan.target, projects, yes = false) else echo(toolText.installHint)
    }

    private fun echo(message: String, err: Boolean = false) = command.echo(message, err = err)

    private fun stop(message: String): Nothing {
        echo(message, err = true)
        throw ProgramResult(1)
    }

    /** [3] 묶음의 내용과 묶을 때 빠진 것 */
    private fun render(contents: BundleContents) = buildString {
        appendLine(text.contents(contents.projects.size, contents.projects.sumOf { it.files }, formatSize(contents.projects.sumOf { it.bytes })))
        wrap(contents.projects.map { printable(it.name) }).forEach { appendLine("    $it") }
        contents.notes.groupBy({ it.second }, { it.first }).toSortedMap(compareByDescending<NoteKind> { it.lost }.thenBy { it })
            .forEach { (kind, paths) -> appendGroup(text.note(kind), paths) }
    }

    /** [4] 복원할 것과 건너뛸 것 */
    private fun render(plan: RestorePlan) = buildString {
        appendLine(text.plan(plan.projects.size, plan.projects.sumOf { it.files }, formatSize(plan.projects.sumOf { it.bytes }), plan.target.pathString))
        appendProblems(plan.problems)
    }

    private fun StringBuilder.appendProblems(problems: List<RestoreProblem>) =
        problems.groupBy({ it.kind }, { it.path }).toSortedMap().forEach { (kind, paths) -> appendGroup(text.problem(kind), paths) }

    private fun StringBuilder.appendGroup(title: String, paths: List<String>) {
        appendLine().appendLine("$title (${paths.size})")
        wrap(paths.map(::printable)).forEach { appendLine("    $it") }
    }
}
