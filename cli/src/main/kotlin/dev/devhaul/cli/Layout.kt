package dev.devhaul.cli

import com.github.ajalt.mordant.rendering.TextColors.brightGreen
import com.github.ajalt.mordant.rendering.TextColors.brightRed
import com.github.ajalt.mordant.rendering.TextColors.brightYellow
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextStyles.bold
import java.nio.charset.Charset

/**
 * 명령들이 함께 쓰는 화면의 모양. 제목 아래에 기호가 붙은 항목을 두고, 그 아래에 이름을 들여 쓴다.
 * 색이 없어도 알 수 있게 기호나 글로도 상태를 나타낸다.
 *
 * @property window 창의 너비. 줄을 바꾸지 않으려면 null
 */
internal class Layout(charset: Charset, private val window: Int?) {
    private val marks = marksFor(charset)

    /** 있거나 잘된 것 */
    val good = brightGreen(marks.danger)

    /** 사람이 챙겨야 하는 것 */
    val caution = brightYellow(marks.caution)

    /** 잃을 수 있는 것 */
    val danger = brightRed(marks.danger)

    /** 없거나 실패한 것 */
    val bad = brightRed(marks.failed)

    /** 알아 두면 되는 것 */
    val minor = gray(marks.caution)

    fun title(text: String) = fold(text).joinToString("\n") { bold(it) }

    fun paragraph(text: String) = fold(text).joinToString("\n")

    fun hint(text: String) = fold(text).joinToString("\n") { gray(it) }

    /** [1] 제목과 그 아래의 항목들. 항목이 없으면 null */
    fun section(title: String, items: List<String>) = if (items.isEmpty()) null else (listOf(title(title)) + items).joinToString("\n")

    /** [2] 기호가 붙은 한 항목 */
    fun item(mark: String, text: String) = "  $mark " + fold(text, 4).joinToString("\n    ")

    /** [3] 항목과 거기에 속한 이름들. 이름을 줄여 보여 줄 때도 [count] 는 실제 개수. 이름이 없으면 null */
    fun group(mark: String, title: String, names: List<String>, count: Int = names.size) =
        if (names.isEmpty()) null else item(mark, "$title ($count)") + under(names)

    /** 이름마다 한 줄. 크기 같은 짧은 설명은 오른쪽에 맞춤 */
    fun rows(mark: String, title: String, rows: List<Pair<String, String>>, count: Int = rows.size): String? {
        if (rows.isEmpty()) return null
        val names = rows.maxOf { cellWidth(it.first) }
        return item(mark, "$title ($count)") + rows.joinToString("") { (name, note) ->
            "\n      $name" + if (note.isEmpty()) "" else " ".repeat(names - cellWidth(name) + 2) + gray(note)
        }
    }

    fun under(names: List<String>) = names(names, 6).joinToString("") { "\n      ${gray(it)}" }

    /** 항목 아래의 설명 */
    fun detail(text: String) = fold(text, 6).joinToString("\n") { "      ${gray(it)}" }

    private fun names(names: List<String>, indent: Int) = if (window == null) wrap(names) else wrap(names, window - indent)

    private fun fold(text: String, indent: Int = 0) = foldWords(text, window?.let { (it - indent).coerceAtLeast(1) })
}
