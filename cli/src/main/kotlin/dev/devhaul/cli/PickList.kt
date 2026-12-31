package dev.devhaul.cli

import com.github.ajalt.mordant.animation.textAnimation
import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.input.enterRawMode
import com.github.ajalt.mordant.rendering.TextColors.brightCyan
import com.github.ajalt.mordant.terminal.Terminal
import dev.devhaul.core.pack.PackPlan
import java.nio.file.Path

/** 사용자가 고른 프로젝트와 비밀 파일. */
data class Picked(val projects: Set<Path>, val secrets: Set<Path>)

/**
 * 묶을 프로젝트와 비밀 파일을 고르는 목록. 화면이나 키보드를 직접 다루지 않는다.
 * - 프로젝트는 모두 고른 채로, 비밀 파일은 [chosen] 만 고른 채로 시작한다
 * - 비밀 파일은 한꺼번에 고를 수 없다
 */
class PickList(root: Path, plan: PackPlan, chosen: Set<Path>, private val text: PackMessages) {
    private class Row(val path: Path, val project: Path, val name: String, val size: Long, val note: String) {
        val isProject get() = path == project
    }

    private val rows = plan.projects.flatMap { project ->
        val size = plan.files.filter { it.path.startsWith(project) }.sumOf { it.size }
        listOf(Row(project, project, displayName(root, project), size, "")) +
            plan.secrets.filter { it.path.startsWith(project) }.map {
                Row(it.path, project, displayName(project, it.path), it.size, if (it.bulk) text.pickSecret else text.pickKey)
            }
    }
    private val projects = plan.projects.toMutableSet()
    private val secrets = chosen.toMutableSet()
    private var cursor = 0
    private var top = 0

    val picked get() = Picked(projects.toSet(), secrets.toSet())

    /** 고를 것이 없는지. 프로젝트 하나뿐이면 묻지 않는다 */
    val trivial get() = rows.size < 2

    /** [1] 누른 키를 반영하고 이어서 할 일을 알림 */
    fun press(event: KeyboardEvent): Next {
        if (event.ctrl) return if (event.key == "c") Next.CANCEL else Next.CONTINUE
        when (event.key) {
            "ArrowUp" -> cursor = (cursor - 1).mod(rows.size)
            "ArrowDown" -> cursor = (cursor + 1).mod(rows.size)
            "Home" -> cursor = 0
            "End" -> cursor = rows.lastIndex
            " " -> toggle(rows[cursor])
            // 한글 입력 상태에서 A 자리의 글자
            "a", "A", "ㅁ" -> toggleAll()
            "Enter" -> if (projects.isNotEmpty()) return Next.DONE
            "Escape" -> return Next.CANCEL
        }
        return Next.CONTINUE
    }

    /** [2] 프로젝트를 빼면 그 안의 비밀 파일도 빼고, 비밀 파일을 고르면 그 프로젝트도 고름 */
    private fun toggle(row: Row) {
        when {
            !row.isProject -> if (!secrets.remove(row.path)) {
                secrets.add(row.path)
                projects.add(row.project)
            }
            projects.remove(row.path) -> secrets.removeIf { it.startsWith(row.path) }
            else -> projects.add(row.path)
        }
    }

    private fun toggleAll() {
        val all = rows.filter { it.isProject }.map { it.path }
        if (projects.size == all.size) {
            projects.clear()
            secrets.clear()
        } else {
            projects.addAll(all)
        }
    }

    /** [3] 창에 들어가는 만큼 그림. 목록이 더 있으면 위아래에 `...` 을 보여 줌 */
    fun lines(width: Int, height: Int): List<String> {
        // 창이 낮으면 안내보다 목록이 먼저다
        val head = (listOf(text.pickTitle) + foldWords(text.pickKeys, width)).take((height - 5).coerceAtLeast(1))
        val room = (height - head.size - 4).coerceIn(1, rows.size)
        top = top.coerceIn((cursor - room + 1).coerceAtLeast(0), cursor).coerceAtMost(rows.size - room)
        val names = rows.maxOf { cellWidth(label(it)) }
        val shown = rows.subList(top, top + room).mapIndexed { index, row ->
            val here = top + index == cursor
            val label = label(row)
            val line = "${if (here) ">" else " "} $label${" ".repeat(names - cellWidth(label))}  ${formatSize(row.size)}  ${row.note}".trimEnd()
            fit(line, width).let { if (here) brightCyan(it) else it }
        }
        val size = rows.filter { if (it.isProject) it.path in projects else it.path in secrets }.sumOf { it.size }
        val count = if (projects.isEmpty()) text.pickNothing else
            text.pickCount(projects.size, rows.count { it.isProject }, secrets.size, rows.count { !it.isProject }, formatSize(size))
        return head + (if (top > 0) MORE else "") + shown + (if (top + room < rows.size) MORE else "") + fit(count, width)
    }

    private fun label(row: Row): String {
        val mark = if (row.path in projects || row.path in secrets) "[x]" else "[ ]"
        return if (row.isProject) "$mark ${row.name}" else "    $mark ${row.name}"
    }

    enum class Next { CONTINUE, DONE, CANCEL }

    private companion object {
        const val MORE = "  ..."
    }
}

/** 터미널에 목록을 그리고 키를 받는다. 취소하면 null */
internal fun PickList.show(terminal: Terminal): Picked? {
    val animation = terminal.textAnimation<String> { it }
    terminal.cursor.hide(showOnExit = true)
    try {
        return terminal.enterRawMode().use { keys ->
            var next = PickList.Next.CONTINUE
            while (next == PickList.Next.CONTINUE) {
                terminal.updateSize()
                animation.update(lines(terminal.size.width - 1, terminal.size.height).joinToString("\n"))
                next = press(keys.readKey())
            }
            picked.takeIf { next == PickList.Next.DONE }
        }
    } finally {
        animation.clear()
        terminal.cursor.show()
    }
}
