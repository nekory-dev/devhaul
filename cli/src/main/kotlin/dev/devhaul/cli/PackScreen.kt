package dev.devhaul.cli

import com.github.ajalt.mordant.rendering.TextColors.brightGreen
import com.github.ajalt.mordant.rendering.TextColors.brightRed
import com.github.ajalt.mordant.rendering.TextColors.brightYellow
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextStyles.bold
import dev.devhaul.core.pack.NoteKind
import dev.devhaul.core.pack.SecretFile
import java.nio.charset.Charset
import java.nio.file.Path
import kotlin.io.path.name

/**
 * 묶을 것과 묶지 않는 것을 보여 주는 화면. 뺀 것은 이유와 함께 모두 알린다.
 *
 * @property leftOut 목록에서 고르지 않은 프로젝트
 * @property window 창의 너비. 줄을 바꾸지 않으려면 null
 */
internal class PackScreen(
    private val text: PackMessages,
    private val selection: Selection,
    private val leftOut: List<Path>,
    charset: Charset,
    private val window: Int?,
) {
    private val root = selection.root
    private val plan = selection.plan
    private val marks = marksFor(charset)
    private val notes = plan.notes.groupBy { it.kind }.mapValues { (_, notes) -> notes.map { it.path } }

    /** 통째로 못 묶는 저장소는 묶을 것으로 세지 않는다 */
    private val projects = (plan.projects - notes[NoteKind.GIT_FAILED].orEmpty().toSet()).map { displayName(root, it) }

    fun render(): String {
        val (packed, left) = plan.secrets.partition { it.path in selection.secrets }
        val size = plan.files.sumOf { it.size } + packed.sumOf { it.size }
        val going = listOfNotNull(
            // 이름만으로 뜻이 통해 제목을 따로 쓰지 않는다
            projects.takeIf { it.isNotEmpty() }?.let { "  ${brightGreen(marks.danger)} " + names(it, 4).joinToString("\n    ") },
            secrets(brightGreen(marks.danger), packed, text.pickKey),
            group(NoteKind.GIT_ELSEWHERE, brightYellow(marks.caution)),
        )
        val failed = NoteKind.entries.filter { it.lost }.mapNotNull { group(it, brightRed(marks.danger)) }
        val staying = listOfNotNull(
            secrets(brightYellow(marks.caution), left, text.keyOnly),
            fold(text.secretHint, 6).joinToString("\n") { "      ${gray(it)}" }.takeIf { left.isNotEmpty() && !selection.picked },
            group(text.leftOut, leftOut.map { displayName(root, it) }, leftOut.size),
            group(text.outside, outside(), plan.outside.size, MAX_OUTSIDE),
        ) + listOf(NoteKind.JUNCTION, NoteKind.SPECIAL, NoteKind.SECRET, NoteKind.REGENERATED).mapNotNull { group(it, gray(marks.caution)) }

        return listOfNotNull(
            bold(text.summary(projects.size, plan.files.size + packed.size, formatSize(size))),
            going.joinToString("\n").takeIf { it.isNotEmpty() },
            section(text.failedTitle, failed),
            section(text.stayingTitle, staying),
            fold(text.limits).joinToString("\n") { gray(it) },
        ).joinToString("\n\n", postfix = "\n")
    }

    private fun section(title: String, groups: List<String>) =
        if (groups.isEmpty()) null else (listOf(bold(title)) + groups).joinToString("\n")

    /** [1] 같은 이유로 묶은 이름. 다시 만들 수 있는 것은 많고 이름이 되풀이되므로 이름마다 센다. 전체 목록은 묶음에 적는다 */
    private fun group(kind: NoteKind, mark: String): String? {
        val paths = notes[kind] ?: return null
        val names = if (kind == NoteKind.REGENERATED) countByName(paths) else paths.map { displayName(root, it) }
        return group(text.reason(kind), names, paths.size, if (kind.lost) Int.MAX_VALUE else MAX_NAMES, mark)
    }

    private fun group(title: String, names: List<String>, count: Int, limit: Int = Int.MAX_VALUE, mark: String = gray(marks.caution)): String? {
        if (names.isEmpty()) return null
        val shown = names.take(limit) + if (names.size > limit) listOf(text.more(names.size - limit)) else emptyList()
        return heading(mark, title, count) + names(shown, 6).joinToString("") { "\n      ${gray(it)}" }
    }

    private fun heading(mark: String, title: String, count: Int) = "  $mark " + fold("$title ($count)", 4).joinToString("\n    ")

    private fun outside(): List<String> {
        val (system, others) = plan.outside.partition(::isMacMetadata)
        return others.map { displayName(root, it) } + countByName(system)
    }

    /** [2] 비밀 파일은 하나도 줄이지 않고 크기와 함께 보여 줌 */
    private fun secrets(mark: String, secrets: List<SecretFile>, keyNote: String): String? {
        if (secrets.isEmpty()) return null
        val width = secrets.maxOf { cellWidth(displayName(root, it.path)) }
        val sizes = secrets.maxOf { formatSize(it.size).length }
        return heading(mark, text.secrets, secrets.size) + secrets.joinToString("") {
            val name = displayName(root, it.path)
            val key = if (it.bulk) "" else "  ($keyNote)"
            "\n      $name${" ".repeat(width - cellWidth(name))}  ${gray(formatSize(it.size).padStart(sizes) + key)}"
        }
    }

    private fun names(names: List<String>, indent: Int) = if (window == null) wrap(names) else wrap(names, window - indent)

    private fun fold(text: String, indent: Int = 0) = foldWords(text, window?.let { (it - indent).coerceAtLeast(1) })
}

private const val MAX_NAMES = 10
private const val MAX_OUTSIDE = 30

/** macOS 가 다른 디스크에 복사할 때 파일마다 만드는 부속 파일 */
private fun isMacMetadata(path: Path) = path.name.startsWith("._")

/** [3] 이름마다 개수. 많은 것부터 */
private fun countByName(paths: List<Path>): List<String> =
    paths.groupingBy { if (isMacMetadata(it)) "._*" else displayName(it.parent, it) }.eachCount().entries
        .sortedByDescending { it.value }.map { (name, count) -> if (count == 1) name else "$name ($count)" }
