package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import dev.devhaul.core.pack.BundleContents
import dev.devhaul.core.pack.WrongPasswordException
import java.nio.charset.Charset

/**
 * 묶음을 확인하고 복원한다.
 * - 복원할 폴더를 `--to` 로 받지 않았으면 묻는다. `--preview` 이거나 물을 수 없으면 내용만 보여 준다
 * - 계획을 보여 주고 확인받은 뒤에 쓴다
 * - 복원하지 못한 것이 하나라도 있으면 1 로 끝낸다
 */
class Unpack(
    messages: Messages,
    private val input: UserInput = ConsoleInput,
    system: ToolSystem = ToolSystem(),
    charset: Charset = System.out.charset(),
) : CliktCommand(name = "unpack") {
    private val text = messages.unpack
    private val restorer = BundleRestorer(this, messages, input, system, charset)

    private val bundle by argument("bundle").path(mustExist = true, canBeDir = false).help(text.bundleHelp)
    private val to by option("--to", help = text.toHelp).path(canBeFile = false)
    private val preview by option("--preview", help = text.previewHelp).flag()
    private val yes by option("--yes", help = text.yesHelp).flag()

    override fun help(context: Context) = text.help

    override fun run() {
        val previewOnly = preview || to == null && !input.interactive
        if (!previewOnly && !yes && !input.interactive) stop(text.confirmNeeded)
        val contents = open()
        if (previewOnly) echo(text.preview) else restorer.restoreInto(contents, to ?: restorer.askFolder(), yes)
    }

    /** [1] 묶음 열기. 비밀번호가 틀리면 다시 묻고, 그냥 Enter 를 누르면 그만둠 */
    private fun open(): BundleContents {
        while (true) {
            val password = input.password(text.password)
            if (password.isNullOrEmpty()) stop(text.cancelled)
            try {
                return restorer.open(bundle, password)
            } catch (e: WrongPasswordException) {
                if (!input.interactive) stop(text.wrongPassword)
                echo("${text.wrongPassword}\n${text.tryAgain}\n", err = true)
            }
        }
    }

    private fun stop(message: String): Nothing {
        echo(message, err = true)
        throw ProgramResult(1)
    }
}
