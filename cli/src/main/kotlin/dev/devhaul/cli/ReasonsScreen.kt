package dev.devhaul.cli

import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextStyles.bold
import dev.devhaul.core.pack.Advice
import dev.devhaul.core.pack.Mark
import java.nio.charset.Charset
import java.nio.file.Path

/**
 * 프로젝트마다 필요해 보이는지와 그렇게 본 이유를 보여 주는 화면
 * - 필요 없어 보이는 것부터 보여 준다
 * - 긴 줄은 자르지 않고 다음 줄로 넘긴다
 */
internal fun reasonsScreen(root: Path, advice: Advice, text: PackMessages, charset: Charset) = ScrollScreen(text.reasonsTitle, text, charset) { width ->
    Mark.entries.reversed().flatMap { mark ->
        val projects = advice.projects.filter { advice.mark(it) == mark }
        if (projects.isEmpty()) return@flatMap emptyList()
        listOf(bold(fit("${text.mark(mark)} (${projects.size})", width))) + projects.flatMap { project ->
            val why = wrap(listOf(text.place(project.place)) + text.reasonList(project), width - 6)
            breakLine(displayName(root, project.path), width - 2).map { "  $it" } + why.flatMap { breakLine(it, width - 6) }.map { gray("      $it") }
        } + ""
    }.dropLast(1)
}

/** 이유나 자세한 내용을 여닫는 키. 한글 입력 상태에서 R 자리의 글자도 받음 */
internal val REASON_KEYS = setOf("r", "R", "ㄱ", "ㄲ")

/** 전체 중 지금 보이는 곳 */
internal fun position(top: Int, shown: Int, all: Int) = "${top + 1}-${top + shown} / $all"

/** 너비에서 글자를 끊어 다음 줄로 넘김 */
internal fun breakLine(line: String, width: Int): List<String> {
    val first = fit(line, width.coerceAtLeast(2))
    return if (first.length == line.length) listOf(line) else listOf(first) + breakLine(line.drop(first.length), width)
}

/** 키 안내. 한 줄에 다 못 쓰면 묶음마다 나누고, 그래도 길면 키 사이에서 나눔. 키와 그 뜻은 떨어지지 않음 */
internal fun keyLines(groups: List<String>, width: Int): List<String> {
    val line = groups.joinToString(KEY_GAP)
    if (cellWidth(line) <= width) return listOf(line)
    return groups.flatMap { group ->
        group.split(KEY_GAP).fold(emptyList<String>()) { lines, key ->
            val last = lines.lastOrNull()
            if (last == null || cellWidth(last + KEY_GAP + key) > width) lines + key else lines.dropLast(1) + (last + KEY_GAP + key)
        }
    }.map { fit(it, width) }
}

/** 이름과 크기. 좁으면 이름을 줄임. 크기가 잘리면 다른 크기로 보이기 때문임 */
internal fun nameAndSize(name: String, size: String, names: Int, sizes: Int, width: Int): String {
    val room = names.coerceAtMost(width - sizes - 2).coerceAtLeast(4)
    val short = if (cellWidth(name) <= room) name else fit(name, room - 2) + ".."
    return fit("$short${" ".repeat(room - cellWidth(short))}  ${size.padStart(sizes)}", width)
}

private const val KEY_GAP = "   "
