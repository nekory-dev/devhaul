package dev.devhaul.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.transfer.DEFAULT_PORT
import dev.devhaul.core.transfer.SendEvent
import dev.devhaul.core.transfer.WorkFolder
import dev.devhaul.core.transfer.localAddresses
import dev.devhaul.core.transfer.newTransferCode
import dev.devhaul.core.transfer.openSender
import java.io.IOException
import java.net.InetAddress
import java.time.Duration

/**
 * 프로젝트를 묶어 같은 네트워크의 새 컴퓨터로 보낸다.
 * - 새로 만든 코드가 묶음의 비밀번호이다. 화면에만 보여 주고 네트워크로는 보내지 않는다
 * - 새 컴퓨터가 복원을 마치거나, 연결 없이 시간이 지나면 끝낸다
 */
class Send(
    messages: Messages,
    input: UserInput = ConsoleInput,
    private val idle: Duration = Duration.ofHours(1),
    private val listenOn: InetAddress? = null,
    private val addresses: () -> List<String> = ::localAddresses,
) : PackingCommand("send", messages, input) {
    private val transfer = messages.transfer

    override fun help(context: Context) = transfer.sendHelp

    override fun run() {
        val selection = select(pick = true)
        confirmSecrets(selection)
        val hosts = addresses().ifEmpty { stop(transfer.noNetwork) }
        val folder = WorkFolder.create(selection.bytes) ?: stop(transfer.noSpace(formatSize(selection.bytes)))
        val complete = folder.use {
            val code = newTransferCode()
            val result = pack(selection, it.path.resolve("bundle.haul"), code)
            val sender = try {
                openSender(result.bundle, result.receipt, listenOn, ::report)
            } catch (e: IOException) {
                stop(transfer.cannotListen(e.message ?: e.toString()))
            }
            sender.use {
                val suffix = if (sender.port == DEFAULT_PORT) "" else ":${sender.port}"
                echo(transfer.ready(formatSize(result.bundleSize)))
                echo("\n  1. ${transfer.runThis}\n       devhaul receive ${hosts.first()}$suffix\n  2. ${transfer.typeCode}\n       $code\n")
                if (hosts.size > 1) echo(transfer.otherAddresses(hosts.drop(1).joinToString { host -> host + suffix }))
                if (OperatingSystem.detect() == OperatingSystem.WINDOWS) echo(transfer.firewall)
                echo(transfer.waiting(idle.toMinutes()))
                if (!sender.awaitReceived(idle)) stop(transfer.timedOut)
            }
            result.unreadable.isEmpty() && !selection.lost
        }
        echo(transfer.sent)
        if (!complete) throw ProgramResult(1)
    }

    private fun report(event: SendEvent, address: String) = echo(
        when (event) {
            SendEvent.STARTED -> transfer.connected(address)
            SendEvent.INTERRUPTED -> transfer.interrupted(address)
        },
        err = true,
    )
}
