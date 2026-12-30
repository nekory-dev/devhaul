package dev.devhaul.cli

import com.github.ajalt.mordant.animation.textAnimation
import com.github.ajalt.mordant.terminal.Terminal
import java.nio.charset.Charset
import kotlin.concurrent.thread

/**
 * 오래 걸리는 동안 한 줄을 제자리에서 바꿔 보여 주고, 끝나면 지운다.
 * - 터미널이 아니면 아무것도 쓰지 않는다. 파일이나 다른 프로그램으로 넘긴 결과에 섞이지 않는다
 */
internal class ProgressLine(private val terminal: Terminal, enabled: Boolean, charset: Charset) : AutoCloseable {
    @Volatile
    private var message = ""

    @Volatile
    private var running = enabled && terminal.terminalInfo.outputInteractive

    private val frames = if (charset.canEncode() && charset.newEncoder().canEncode(DOTS)) DOTS else "|/-\\"
    private val animation = terminal.textAnimation<String> { it }
    private val worker = if (running) thread(isDaemon = true, name = "progress", block = ::draw) else null

    fun show(message: String) {
        this.message = message
    }

    override fun close() {
        if (worker == null) return
        running = false
        worker.join()
        animation.clear()
    }

    private fun draw() {
        var frame = 0
        while (running) {
            if (message.isNotEmpty()) animation.update(fit("${frames[frame++ % frames.length]} ${printable(message)}", terminal.size.width - 1))
            Thread.sleep(100)
        }
    }

    private companion object {
        const val DOTS = "⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏"
    }
}

/** 줄이 넘치면 지울 때 어긋나므로 터미널의 너비에 맞춰 자른다 */
internal fun fit(line: String, width: Int): String {
    var used = 0
    return line.takeWhile { char ->
        used += cellWidth(char.toString())
        used <= width
    }
}
