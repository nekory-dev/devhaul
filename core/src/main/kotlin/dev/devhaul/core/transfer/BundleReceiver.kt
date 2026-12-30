package dev.devhaul.core.transfer

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.io.path.outputStream

private const val CONNECT_TIMEOUT = 10_000
private const val READ_TIMEOUT = 60_000

/** 접속했지만 devhaul send 가 아니거나 규약이 다른 버전 */
class NotSenderException : IOException("not a devhaul sender")

/**
 * 보내는 컴퓨터와의 연결.
 * - 받은 것은 [dev.devhaul.core.pack.openBundle] 이 코드로 확인하기 전까지 믿으면 안 된다
 *
 * @property size 상대가 알린 묶음의 크기
 */
class SenderConnection internal constructor(private val socket: Socket, private val input: DataInputStream, val size: Long) : AutoCloseable {
    /** [1] 묶음을 새 파일에 받음. 알린 크기까지만 읽음. [onProgress] 는 받은 바이트 수 */
    fun download(file: Path, onProgress: (Long) -> Unit = {}) {
        socket.soTimeout = READ_TIMEOUT
        file.outputStream(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { output ->
            val buffer = ByteArray(1 shl 16)
            var received = 0L
            while (received < size) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), size - received).toInt())
                if (read == -1) throw EOFException("connection closed")
                output.write(buffer, 0, read)
                received += read
                onProgress(received)
            }
        }
    }

    /** [2] 다 받았다고 알림. 그동안 연결이 끊겼으면 false */
    fun confirm(receipt: String): Boolean = try {
        socket.getOutputStream().write(receipt.toByteArray())
        true
    } catch (_: IOException) {
        false
    }

    override fun close() = socket.close()
}

/** [3] 보내는 컴퓨터에 접속. 접속하지 못하면 [IOException], 상대가 다른 프로그램이면 [NotSenderException] */
fun connectToSender(host: String, port: Int): SenderConnection {
    val socket = Socket()
    try {
        socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT)
        socket.keepAlive = true
        socket.getOutputStream().write(HELLO)
        val input = DataInputStream(socket.getInputStream())
        if (!readHello(socket, input)) throw NotSenderException()
        val size = input.readLong()
        if (size <= 0) throw NotSenderException()
        return SenderConnection(socket, input, size)
    } catch (e: Exception) {
        socket.close()
        throw e
    }
}

/** [4] `주소` 또는 `주소:포트`. 읽을 수 없으면 null */
fun parseAddress(text: String): Pair<String, Int>? {
    val match = Regex("""([A-Za-z0-9.-]+)(?::(\d{1,5}))?""").matchEntire(text.trim()) ?: return null
    val port = match.groupValues[2].ifEmpty { null }?.toInt() ?: DEFAULT_PORT
    return if (port in 1..65535) match.groupValues[1] to port else null
}
