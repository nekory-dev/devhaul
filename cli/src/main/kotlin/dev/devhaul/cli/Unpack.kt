package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import dev.devhaul.core.pack.WrongPasswordException

/**
 * 묶음을 확인하고 복원한다.
 * - `--to` 가 없으면 내용만 보여 준다. 있으면 계획을 보여 주고 확인받은 뒤에 쓴다
 * - 복원하지 못한 것이 하나라도 있으면 1 로 끝낸다
 */
class Unpack(
    messages: Messages,
    private val input: UserInput = ConsoleInput,
    system: ToolSystem = ToolSystem(),
) : CliktCommand(name = "unpack") {
    private val text = messages.unpack
    private val restorer = BundleRestorer(this, messages, input, system)

    private val bundle by argument("bundle").path(mustExist = true, canBeDir = false).help(text.bundleHelp)
    private val to by option("--to", help = text.toHelp).path(canBeFile = false)
    private val yes by option("--yes", help = text.yesHelp).flag()

    override fun help(context: Context) = text.help

    override fun run() {
        val folder = to
        if (folder != null && !yes && !input.interactive) stop(text.confirmNeeded)
        val password = input.password(text.password) ?: stop(text.cancelled)
        val contents = try {
            restorer.open(bundle, password)
        } catch (e: WrongPasswordException) {
            stop(text.wrongPassword)
        }
        if (folder == null) echo(text.preview) else restorer.restoreInto(contents, folder, yes)
    }

    private fun stop(message: String): Nothing {
        echo(message, err = true)
        throw ProgramResult(1)
    }
}
