package dev.devhaul.cli

import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.rendering.TextColors.brightCyan
import com.github.ajalt.mordant.rendering.TextColors.brightGreen
import com.github.ajalt.mordant.rendering.TextColors.brightRed
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextStyles.bold
import dev.devhaul.core.pack.Advice
import dev.devhaul.core.pack.PackPlan
import dev.devhaul.core.pack.SecretFile
import dev.devhaul.core.pack.Whereabouts
import java.nio.charset.Charset
import java.nio.file.Path

/** 사용자가 고른 프로젝트와 비밀 파일. */
data class Picked(val projects: Set<Path>, val secrets: Set<Path>)

/**
 * 묶을 프로젝트와 비밀 파일을 고르는 목록. 화면이나 키보드를 직접 다루지 않는다.
 * - 프로젝트는 [taking] 만, 비밀 파일은 [chosen] 만 고른 채로 시작한다
 * - 비밀 파일과 프로젝트가 아닌 것은 한꺼번에 고를 수 없다
 * - 두고 가기로 한 프로젝트와 프로젝트가 아닌 것을 맨 위에 둔다. 고르는 동안 자리는 바뀌지 않는다
 * - 필요해 보이는지와 이유는 따로 여는 화면에 있다
 */
class PickList(
    private val root: Path,
    private val plan: PackPlan,
    chosen: Set<Path>,
    private val text: PackMessages,
    private val charset: Charset,
    taking: Set<Path> = plan.projects.toSet() - plan.extras,
    private val advice: Advice? = null,
) : Screen<Picked> {
    private class Row(val path: Path, val project: Path, val name: String, val size: Long, val note: String = "") {
        val isProject get() = path == project
        val label get() = if (isProject) name else INDENT + name
    }

    private val rows = plan.projects.sortedBy { if (it in taking) 2 else if (it in plan.extras) 1 else 0 }.flatMap { project ->
        val single = plan.secrets.find { it.path == project }
        if (single != null) return@flatMap listOf(Row(project, project, displayName(root, project), single.size, note(single)))
        val size = plan.files.filter { it.path.startsWith(project) }.sumOf { it.size }
        listOf(Row(project, project, displayName(root, project), size, if (project in plan.extras) text.notProject else "")) +
            plan.secrets.filter { it.path.startsWith(project) }.map {
                Row(it.path, project, displayName(project, it.path), it.size, note(it))
            }
    }
    private val projects = taking.toMutableSet()
    private val secrets = chosen.toMutableSet()
    private val encoder = if (charset.canEncode()) charset.newEncoder() else null
    private val marks = if (encoder?.canEncode("●○") == true) "●" to "○" else "[x]" to "[ ]"
    private val arrows = arrowsFor(charset)
    private val sizes = rows.maxOf { formatSize(it.size).length }
    private var cursor = 0
    private var top = 0
    private var page = 1
    private var reasons: ScrollScreen? = null

    private fun note(secret: SecretFile) = if (secret.bulk) text.pickSecret else text.pickKey

    override val picked get() = Picked(projects.toSet(), secrets.toSet())

    /** 고를 것이 없는지. 프로젝트 하나뿐이면 묻지 않는다 */
    val trivial get() = rows.size < 2

    /** [1] 누른 키를 반영하고 이어서 할 일을 알림 */
    override fun press(event: KeyboardEvent): Screen.Next {
        if (event.ctrl) return if (event.key == "c") Screen.Next.CANCEL else Screen.Next.CONTINUE
        reasons?.let {
            if (it.press(event) == Screen.Next.CANCEL) reasons = null
            return Screen.Next.CONTINUE
        }
        when (event.key) {
            "ArrowUp" -> cursor = (cursor - 1).mod(rows.size)
            "ArrowDown" -> cursor = (cursor + 1).mod(rows.size)
            "Home" -> cursor = 0
            "End" -> cursor = rows.lastIndex
            " " -> toggle(rows[cursor])
            // 한글 입력 상태에서 A 자리의 글자
            "a", "A", "ㅁ" -> toggleAll()
            in REASON_KEYS -> reasons = advice?.let { reasonsScreen(root, it, text, charset) }
            "Enter" -> if (projects.isNotEmpty()) return Screen.Next.DONE
            "Escape" -> return Screen.Next.CANCEL
        }
        return Screen.Next.CONTINUE
    }

    /** 보이는 곳을 넘기고, 커서가 보이는 곳을 벗어나면 가장자리로 옮김 */
    override fun scroll(lines: Int) = reasons?.scroll(lines) ?: run {
        top = (top + lines).coerceIn(0, rows.size - page)
        cursor = cursor.coerceIn(top, top + page - 1)
    }

    /** [2] 프로젝트를 빼면 그 안의 비밀 파일도 빼고, 비밀 파일을 고르면 그 프로젝트도 고름 */
    private fun toggle(row: Row) {
        when {
            !row.isProject -> if (!secrets.remove(row.path)) {
                secrets.add(row.path)
                projects.add(row.project)
            }
            projects.remove(row.path) -> secrets.removeIf { it.startsWith(row.path) }
            else -> {
                projects.add(row.path)
                // 낱개 파일이 비밀 파일이면 그 줄을 고른 것이 곧 비밀 파일을 고른 것이다
                if (plan.secrets.any { it.path == row.path }) secrets.add(row.path)
            }
        }
    }

    private fun toggleAll() {
        val all = plan.projects - plan.extras
        if (projects.containsAll(all)) {
            projects.clear()
            secrets.clear()
        } else {
            projects.addAll(all)
        }
    }

    /**
     * [3] 창에 들어가는 만큼 그림
     * - 목록이 더 있으면 위아래에 `...` 을 보여 줌
     * - 색을 못 보아도 알 수 있게 고른 것과 안 고른 것의 기호가 다름
     */
    override fun lines(width: Int, height: Int): List<String> {
        reasons?.let { return it.lines(width, height) }
        // 창이 낮으면 안내보다 목록이 먼저다
        val keys = keys(width - 2).takeIf { height >= it.size + 8 }.orEmpty().map { gray("  $it") }
        val lost = advice?.projects.orEmpty().count { it.path !in projects && it.place != Whereabouts.ON_REMOTE }
        val loss = lossLines(text, lost, width).takeIf { height >= keys.size + it.size + 8 }.orEmpty()
        val count = foldWords(count(), width - 2).map { fit("  $it", width) }
        val room = (height - keys.size - loss.size - count.size - 4).coerceIn(1, rows.size)
        page = room
        top = top.coerceIn((cursor - room + 1).coerceAtLeast(0), cursor).coerceAtMost(rows.size - room)
        val names = rows.maxOf { cellWidth(it.label) }
        val shown = rows.subList(top, top + room).mapIndexed { index, row -> draw(row, top + index == cursor, names, width) }
        return listOf(bold(fit(text.pickTitle, width)), if (top > 0) MORE else "") + shown +
            (if (top + room < rows.size) MORE else "") + count + loss + keys
    }

    private fun keys(width: Int): List<String> {
        val moving = if (advice == null) text.pickKeys(arrows) else text.pickKeys(arrows) + "   " + text.reasonsKey
        return keyLines(listOf(moving, text.pickEndKeys), width)
    }

    private fun draw(row: Row, here: Boolean, names: Int, width: Int): String {
        val selected = row.path in projects || row.path in secrets
        val mark = if (selected) marks.first else marks.second
        val before = (if (here) "> " else "  ") + if (row.isProject) "" else INDENT
        val label = row.label.removePrefix(INDENT)
        val indent = row.label.length - label.length
        val room = width - before.length - 2
        val body = " " + nameAndSize(label, formatSize(row.size), names - indent, sizes, room)
        // 잘린 말은 다른 뜻으로 읽힐 수 있어, 다 들어갈 때만 적음
        val line = if (row.note.isNotEmpty() && cellWidth(body + row.note) + 2 <= room) "$body  ${row.note}" else body
        return when {
            here -> brightCyan(before) + (if (selected) brightGreen(mark) else mark) + bold(brightCyan(line))
            selected -> before + brightGreen(mark) + line
            else -> gray(before + mark + line)
        }
    }

    private fun count(): String {
        if (projects.isEmpty()) return text.pickNothing
        val size = rows.filter { it.path in projects || it.path in secrets }.sumOf { it.size }
        val extras = projects.count { it in plan.extras }
        return text.pickCount(projects.size - extras, plan.projects.size - plan.extras.size, secrets.size, plan.secrets.size, extras, formatSize(size))
    }

    private companion object {
        const val MORE = "  ..."
        const val INDENT = "    "
    }
}

/** 두고 가면 잃을 수 있는 것이 있을 때의 경고. 프로젝트마다 적지 않고 한 번만 적음 */
internal fun lossLines(text: PackMessages, count: Int, width: Int): List<String> =
    if (count == 0) emptyList() else foldWords(text.lossCount(count), width - 2).map { brightRed(fit("  $it", width)) }
