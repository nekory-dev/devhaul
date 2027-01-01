package dev.devhaul.cli

import dev.devhaul.core.pack.NoteKind
import dev.devhaul.core.pack.ProjectStatus
import dev.devhaul.core.pack.SecretFile
import dev.devhaul.core.pack.Whereabouts
import java.nio.charset.Charset
import java.nio.file.Path
import kotlin.io.path.name

/**
 * 묶을 것과 묶지 않는 것을 보여 주는 화면. 뺀 것은 이유와 함께 모두 알린다.
 *
 * @property leaving 두고 갈 프로젝트
 * @param window 창의 너비. 줄을 바꾸지 않으려면 null
 */
internal class PackScreen(
    private val text: PackMessages,
    private val selection: Selection,
    private val leaving: List<ProjectStatus>,
    charset: Charset,
    window: Int?,
) {
    private val root = selection.root
    private val plan = selection.plan
    private val layout = Layout(charset, window)
    private val notes = plan.notes.groupBy { it.kind }.mapValues { (_, notes) -> notes.map { it.path } }

    /** 통째로 못 묶는 저장소는 묶을 것으로 세지 않는다 */
    private val projects = plan.projects - notes[NoteKind.GIT_FAILED].orEmpty().toSet() - plan.extras

    fun render(): String {
        val (packed, left) = plan.secrets.partition { it.path in selection.secrets }
        val size = plan.files.sumOf { it.size } + packed.sumOf { it.size }
        val going = listOfNotNull(
            sized(layout.good, text.projects, projects),
            // 낱개 비밀 파일은 비밀 파일에서 한 번만 보여 준다
            sized(layout.good, text.extras, plan.extras - packed.map { it.path }.toSet()),
            secrets(layout.good, packed, text.pickKey),
            group(NoteKind.GIT_ELSEWHERE, layout.caution),
        )
        val failed = NoteKind.entries.filter { it.lost }.mapNotNull { group(it, layout.danger) }
        val staying = Whereabouts.entries.mapNotNull(::leftBehind) + listOfNotNull(
            secrets(layout.caution, left, text.keyOnly),
            layout.detail(text.secretHint).takeIf { left.isNotEmpty() && !selection.picked },
            outside(),
        ) + listOf(NoteKind.JUNCTION, NoteKind.SPECIAL, NoteKind.SECRET, NoteKind.REGENERATED).mapNotNull { group(it, layout.minor) }

        return listOfNotNull(
            layout.title(text.summary(projects.size, plan.files.size + packed.size, formatSize(size))),
            going.joinToString("\n").takeIf { it.isNotEmpty() },
            layout.section(text.failedTitle, failed),
            layout.section(text.stayingTitle, staying),
            layout.hint(text.limits),
        ).joinToString("\n\n", postfix = "\n")
    }

    /** [1] 같은 이유로 묶은 이름. 다시 만들 수 있는 것은 많고 이름이 되풀이되므로 이름마다 센다. 전체 목록은 묶음에 적는다 */
    private fun group(kind: NoteKind, mark: String): String? {
        val paths = notes[kind] ?: return null
        val names = if (kind == NoteKind.REGENERATED) countByName(paths) else paths.map { displayName(root, it) }
        return group(text.reason(kind), names, paths.size, if (kind.lost) Int.MAX_VALUE else MAX_NAMES, mark)
    }

    private fun group(title: String, names: List<String>, count: Int, limit: Int = Int.MAX_VALUE, mark: String = layout.minor): String? {
        if (names.isEmpty()) return null
        val shown = names.take(limit) + if (names.size > limit) listOf(text.more(names.size - limit)) else emptyList()
        return layout.group(mark, title, shown, count)
    }

    /** 이름마다 한 줄에 크기와 함께. 낱개로 고른 비밀 파일의 크기도 셈 */
    private fun sized(mark: String, title: String, paths: Collection<Path>): String? {
        val sizes = paths.map(::size)
        val width = sizes.maxOfOrNull { it.length } ?: 0
        return layout.rows(mark, title, paths.zip(sizes) { path, size -> displayName(root, path) to size.padStart(width) })
    }

    private fun size(path: Path) = formatSize(
        selection.all.files.filter { it.path.startsWith(path) }.sumOf { it.size } + selection.all.secrets.filter { it.path == path }.sumOf { it.size },
    )

    /** 두고 갈 프로젝트. 다시 구할 수 있는지에 따라 나누고, 승인받을 것이므로 줄이지 않음 */
    private fun leftBehind(place: Whereabouts): String? {
        val mark = if (place == Whereabouts.ON_REMOTE) layout.minor else layout.danger
        return sized(mark, text.leftBehind(place), leaving.filter { it.place == place }.map { it.path })
    }

    /** 프로젝트가 아닌 것. 고를 수 있던 것은 크기도 보여 줌 */
    private fun outside(): String? {
        val (system, others) = plan.outside.partition(::isMacMetadata)
        val sizes = others.associateWith { if (it in selection.all.extras) size(it) else "" }
        val width = sizes.values.maxOfOrNull { it.length } ?: 0
        val names = others.map { displayName(root, it) to sizes.getValue(it).let { size -> if (size.isEmpty()) "" else size.padStart(width) } } + countByName(system).map { it to "" }
        val shown = names.take(MAX_OUTSIDE) + if (names.size > MAX_OUTSIDE) listOf(text.more(names.size - MAX_OUTSIDE) to "") else emptyList()
        return layout.rows(layout.minor, text.outside, shown, plan.outside.size)
    }

    /** [2] 비밀 파일은 하나도 줄이지 않고 크기와 함께 보여 줌 */
    private fun secrets(mark: String, secrets: List<SecretFile>, keyNote: String): String? {
        val sizes = secrets.maxOfOrNull { formatSize(it.size).length } ?: 0
        return layout.rows(mark, text.secrets, secrets.map { displayName(root, it.path) to formatSize(it.size).padStart(sizes) + if (it.bulk) "" else "  ($keyNote)" })
    }
}

private const val MAX_NAMES = 10
private const val MAX_OUTSIDE = 30

/** macOS 가 다른 디스크에 복사할 때 파일마다 만드는 부속 파일 */
private const val MAC_METADATA = "._"

private fun isMacMetadata(path: Path) = path.name.startsWith(MAC_METADATA)

/** [3] 이름마다 개수. 많은 것부터 */
private fun countByName(paths: List<Path>) = counted(paths.map { displayName(it.parent, it) })

/** macOS 의 부속 파일은 이름이 모두 달라 하나로 센다 */
internal fun counted(names: List<String>): List<String> =
    names.groupingBy { if (it.startsWith(MAC_METADATA)) "$MAC_METADATA*" else it }.eachCount().entries
        .sortedByDescending { it.value }.map { (name, count) -> if (count == 1) name else "$name ($count)" }
