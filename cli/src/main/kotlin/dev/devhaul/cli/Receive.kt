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
import dev.devhaul.core.transfer.NotSenderException
import dev.devhaul.core.transfer.SenderConnection
import dev.devhaul.core.transfer.TypedCode
import dev.devhaul.core.transfer.WorkFolder
import dev.devhaul.core.transfer.connectToSender
import dev.devhaul.core.transfer.parseAddress
import dev.devhaul.core.transfer.parseTransferCode
import java.io.IOException
import java.net.ConnectException
import java.nio.charset.Charset
import java.nio.file.InvalidPathException
import java.nio.file.Path
import kotlin.io.path.pathString

/**
 * 옛 컴퓨터의 `send` 에서 받아 복원한다.
 * - 코드로 묶음 전체를 확인하기 전에는 프로젝트를 쓰지 않는다
 * - 복원을 마쳐야 옛 컴퓨터에 알린다. 중간에 멈추면 같은 명령을 다시 실행할 수 있다
 */
class Receive(
    messages: Messages,
    private val input: UserInput = ConsoleInput,
    system: ToolSystem = ToolSystem(),
    charset: Charset = System.out.charset(),
) : CliktCommand(name = "receive") {
    private val text = messages.transfer
    private val unpackText = messages.unpack
    private val restorer = BundleRestorer(this, messages, input, system, charset)

    private val address by argument("address").help(text.addressHelp)
    private val to by option("--to", help = unpackText.toHelp).path(canBeFile = false)
    private val yes by option("--yes", help = unpackText.yesHelp).flag()

    override fun help(context: Context) = text.receiveHelp

    override fun run() {
        val (host, port) = parseAddress(address) ?: stop(text.badAddress)
        if (!input.interactive && (to == null || !yes)) stop(text.optionsNeeded)
        val code = askCode()
        connect(host, port).use { connection ->
            val folder = WorkFolder.create(connection.size) ?: stop(text.noSpace(formatSize(connection.size)))
            folder.use {
                val bundle = it.path.resolve("bundle.haul")
                download(connection, bundle)
                val contents = open(bundle, code)
                restorer.restoreInto(contents, to ?: askFolder(), yes) {
                    if (!connection.confirm(contents.receipt)) echo(text.cannotTell, err = true)
                }
            }
        }
    }

    /** [1] 코드 입력. 잘못 적은 단어는 접속하기 전에 알려 주고 다시 물음 */
    private fun askCode(): String {
        while (true) {
            val typed = (if (input.interactive) input.line(text.askCode) else input.password(text.askCode)) ?: stop(unpackText.cancelled)
            if (typed.isBlank()) stop(unpackText.cancelled)
            when (val code = parseTransferCode(typed)) {
                is TypedCode.Valid -> return code.code
                is TypedCode.Invalid -> text.badCode(code.words.map(::printable)).let { if (input.interactive) echo(it, err = true) else stop(it) }
            }
        }
    }

    private fun connect(host: String, port: Int): SenderConnection = try {
        connectToSender(host, port)
    } catch (e: NotSenderException) {
        stop(text.notSender)
    } catch (e: ConnectException) {
        stop(text.refused("$host:$port"))
    } catch (e: IOException) {
        stop(text.cannotConnect("$host:$port"))
    }

    private fun download(connection: SenderConnection, bundle: Path) {
        echo(text.receiving(formatSize(connection.size)), err = true)
        var shown = 0L
        try {
            connection.download(bundle) { received ->
                val tenth = received * 10 / connection.size
                if (tenth > shown) echo("    ${tenth * 10}%", err = true)
                shown = tenth
            }
        } catch (e: IOException) {
            stop(text.receiveFailed)
        }
    }

    /** [2] 받은 묶음 열기. 코드가 틀리면 다시 받지 않고 코드만 다시 물음 */
    private fun open(bundle: Path, first: String): BundleContents {
        var code = first
        while (true) {
            try {
                return restorer.open(bundle, code)
            } catch (e: WrongPasswordException) {
                if (!input.interactive) stop(text.wrongCode)
                echo(text.wrongCode, err = true)
                code = askCode()
            }
        }
    }

    /** [3] 풀 곳 묻기. 그냥 Enter 를 누르면 현재 폴더 */
    private fun askFolder(): Path {
        val current = Path.of("").toAbsolutePath()
        while (true) {
            val answer = (input.line(text.askFolder(current.pathString)) ?: stop(unpackText.cancelled)).trim().trim('"')
            try {
                return if (answer == "~" || answer.startsWith("~/") || answer.startsWith("~\\")) {
                    Path.of(System.getProperty("user.home"), answer.drop(1))
                } else {
                    current.resolve(answer)
                }
            } catch (e: InvalidPathException) {
                echo(text.badFolder, err = true)
            }
        }
    }

    private fun stop(message: String): Nothing {
        echo(message, err = true)
        throw ProgramResult(1)
    }
}
