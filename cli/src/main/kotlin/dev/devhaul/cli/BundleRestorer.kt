package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.terminal
import dev.devhaul.core.pack.BundleContents
import dev.devhaul.core.pack.BundledProject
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
import java.nio.charset.Charset
import java.nio.file.Path
import kotlin.io.path.pathString

/** 묶음을 열어 보여 주고 복원한다. `unpack` 과 `receive` 가 함께 쓴다. */
internal class BundleRestorer(
    private val command: CliktCommand,
    messages: Messages,
    private val input: UserInput,
    private val system: ToolSystem,
    charset: Charset,
) {
    private val text = messages.unpack
    private val toolText = messages.tools
    private val layout by lazy { Layout(charset, command.terminal.windowWidth()) }

    /** [1] 묶음 전체를 확인하고 내용을 보여 줌. 비밀번호가 틀리면 [dev.devhaul.core.pack.WrongPasswordException] */
    fun open(bundle: Path, password: String): BundleContents {
        progress(text.verifying)
        val contents = try {
            openBundle(bundle, password)
        } catch (e: DamagedBundleException) {
            stop(text.damaged)
        } catch (e: NewerBundleException) {
            stop(text.newer)
        }
        echo("\n${render(contents)}")
        return contents
    }

    /** 복원할 곳 묻기. 그냥 Enter 를 누르면 현재 폴더. 쓰기 전에 다시 확인받는다 */
    fun askFolder(): Path {
        val current = Path.of("").toAbsolutePath()
        while (true) {
            val typed = input.line(text.askFolder(current.pathString)) ?: stop(text.cancelled)
            typedFolder(typed, current)?.let { return it }
            progress(text.badFolder)
        }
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

        progress(text.restoring)
        val result = try {
            restore(plan) { progress(text.adjusting) }
        } catch (e: NotEnoughSpaceException) {
            stop(text.notEnoughSpace(formatSize(e.needed), formatSize(e.available)))
        } catch (e: RestoreFailedException) {
            stop(text.failed(e.message ?: e.toString()))
        } catch (e: DamagedBundleException) {
            stop(text.damaged)
        }
        onRestored()
        echo("\n${layout.item(layout.good, text.done(plan.projects.count { !it.extra }, result.files, plan.target.pathString))}")
        if (result.lineEndings > 0) echo(layout.item(layout.minor, text.lineEndings(result.lineEndings)))
        problems(result.problems).forEach(::echo)
        val secrets = contents.notes.filter { it.second == NoteKind.SECRET }.map { it.first }
        layout.group(layout.caution, text.missingSecrets, secrets.map(::printable))?.let(::echo)
        echo("")
        prepareTools(plan)
        echo(layout.paragraph(text.next))
        if (plan.problems.isNotEmpty() || result.problems.isNotEmpty()) throw ProgramResult(1)
    }

    /** 복원한 프로젝트에 필요한 도구를 보여 주고, 물어볼 수 있으면 없는 것을 설치한다. 설치하지 않아도 복원은 성공이다 */
    private fun prepareTools(plan: RestorePlan) {
        val projects = plan.projects.filter { !it.extra }.map { plan.target.resolve(it.name) }
        val checks = checkTools(projects, system.inspect())
        echo(renderTools(toolText, layout, plan.target, checks))
        if (checks.none { it.state == ToolState.MISSING }) return
        // --yes 는 복원만 허락한 것이다. 설치는 따로 묻는다
        if (input.interactive) {
            ToolInstaller(toolText, layout, system, input) { echo(it) }.install(plan.target, projects, yes = false)
            echo("")
        } else {
            echo("${layout.paragraph(toolText.installHint)}\n")
        }
    }

    private fun echo(message: String) = command.echo(message)

    private fun progress(message: String) = command.echo(message, err = true)

    private fun stop(message: String): Nothing {
        progress(layout.paragraph(message))
        throw ProgramResult(1)
    }

    /** [3] 묶음의 내용과 묶을 때 빠진 것 */
    private fun render(contents: BundleContents): String {
        val notes = contents.notes.groupBy({ it.second }, { it.first })
        fun group(kind: NoteKind, mark: String) = notes[kind]?.let { paths ->
            // 다시 만들 수 있는 것은 많고 이름이 되풀이되므로 이름마다 센다
            val names = if (kind == NoteKind.REGENERATED) counted(paths.map { it.substringAfterLast('/') }) else paths
            layout.group(mark, text.note(kind), names.map(::printable), paths.size)
        }
        val inside = listOfNotNull(
            sized(text.projects, contents.projects.filter { !it.extra }),
            sized(text.extras, contents.projects.filter { it.extra }),
            group(NoteKind.GIT_ELSEWHERE, layout.caution),
        )
        val lost = NoteKind.entries.filter { it.lost }.mapNotNull { group(it, layout.danger) }
        val absent = listOfNotNull(group(NoteKind.SECRET, layout.caution)) +
            listOf(NoteKind.JUNCTION, NoteKind.SPECIAL, NoteKind.REGENERATED).mapNotNull { group(it, layout.minor) }
        return listOfNotNull(
            layout.title(text.contents(contents.projects.count { !it.extra }, contents.projects.sumOf { it.files }, formatSize(contents.projects.sumOf { it.bytes }))),
            inside.joinToString("\n").takeIf { it.isNotEmpty() },
            layout.section(text.lostTitle, lost),
            layout.section(text.absentTitle, absent),
        ).joinToString("\n\n", postfix = "\n")
    }

    private fun sized(title: String, projects: List<BundledProject>): String? {
        val sizes = projects.map { formatSize(it.bytes) }
        val width = sizes.maxOfOrNull { it.length } ?: 0
        return layout.rows(layout.good, title, projects.zip(sizes) { project, size -> printable(project.name) to size.padStart(width) })
    }

    /** [4] 복원할 것과 건너뛸 것 */
    private fun render(plan: RestorePlan): String {
        val title = text.plan(plan.projects.count { !it.extra }, plan.projects.sumOf { it.files }, formatSize(plan.projects.sumOf { it.bytes }), plan.target.pathString)
        return (listOf(layout.title(title)) + problems(plan.problems)).joinToString("\n", postfix = "\n")
    }

    private fun problems(problems: List<RestoreProblem>) =
        problems.groupBy({ it.kind }, { it.path }).toSortedMap().mapNotNull { (kind, paths) -> layout.group(layout.caution, text.problem(kind), paths.map(::printable)) }
}
