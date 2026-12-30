package dev.devhaul.core.transfer

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.BindException
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.io.path.fileSize
import kotlin.io.path.inputStream

private const val MAX_CONNECTIONS = 8

/** 보내는 동안 일어난 일 */
enum class SendEvent { STARTED, INTERRUPTED }

/**
 * 암호화한 묶음을 같은 네트워크의 컴퓨터에 보낸다.
 * - 접속한 누구나 묶음을 받을 수 있지만 코드가 없으면 열 수 없다
 * - 받은 쪽이 묶음을 열었다는 영수증을 보낼 때까지 연결을 계속 받는다. 끊겨도 다시 받을 수 있다
 *
 * @param port 0 이면 빈 포트
 * @param listenOn 연결을 받을 주소. null 이면 모든 네트워크
 */
class BundleSender(
    private val bundle: Path,
    private val receipt: String,
    port: Int = DEFAULT_PORT,
    listenOn: InetAddress? = null,
    private val onEvent: (SendEvent, String) -> Unit = { _, _ -> },
) : AutoCloseable {
    private val server = ServerSocket()
    private val connections = ConcurrentHashMap.newKeySet<Socket>()
    private val received = CountDownLatch(1)

    val port: Int get() = server.localPort

    init {
        try {
            server.bind(InetSocketAddress(listenOn, port))
        } catch (e: IOException) {
            server.close()
            throw e
        }
        Thread.ofPlatform().daemon().name("send-accept").start(::accept)
    }

    /** [1] 새 컴퓨터가 묶음을 열 때까지 기다림. 연결 없이 [idle] 이 지나면 false */
    fun awaitReceived(idle: Duration): Boolean {
        var last = System.nanoTime()
        while (!received.await(200, TimeUnit.MILLISECONDS)) {
            if (connections.isNotEmpty()) last = System.nanoTime()
            if (System.nanoTime() - last > idle.toNanos()) return false
        }
        return true
    }

    override fun close() {
        server.close()
        connections.forEach { it.close() }
    }

    private fun accept() {
        while (!server.isClosed) {
            val socket = try {
                server.accept()
            } catch (_: IOException) {
                continue
            }
            if (connections.size >= MAX_CONNECTIONS) {
                socket.close()
                continue
            }
            connections.add(socket)
            Thread.ofPlatform().daemon().name("send-connection").start { serve(socket) }
        }
    }

    private fun serve(socket: Socket) {
        val address = socket.inetAddress.hostAddress
        var started = false
        try {
            socket.use {
                val input = DataInputStream(it.getInputStream())
                if (!readHello(it, input)) return
                started = true
                onEvent(SendEvent.STARTED, address)
                val output = DataOutputStream(it.getOutputStream())
                output.write(HELLO)
                output.writeLong(bundle.fileSize())
                bundle.inputStream().use { file -> file.copyTo(output, 1 shl 16) }
                output.flush()
                // 받은 쪽은 묶음을 확인하고 사람의 답을 기다리므로 시간을 제한하지 않는다. 꺼진 컴퓨터는 keepAlive 가 알아낸다
                it.keepAlive = true
                it.soTimeout = 0
                val answer = input.readNBytes(RECEIPT_LENGTH)
                if (MessageDigest.isEqual(answer, receipt.toByteArray())) received.countDown() else onEvent(SendEvent.INTERRUPTED, address)
            }
        } catch (_: IOException) {
            if (started && !server.isClosed) onEvent(SendEvent.INTERRUPTED, address)
        } finally {
            connections.remove(socket)
        }
    }
}

/** [2] 정해진 포트가 쓰이고 있으면 빈 포트로 엶 */
fun openSender(bundle: Path, receipt: String, listenOn: InetAddress? = null, onEvent: (SendEvent, String) -> Unit): BundleSender = try {
    BundleSender(bundle, receipt, DEFAULT_PORT, listenOn, onEvent)
} catch (_: BindException) {
    BundleSender(bundle, receipt, 0, listenOn, onEvent)
}

/**
 * [3] 이 컴퓨터의 IPv4 주소. 다른 컴퓨터로 나갈 때 쓰는 주소가 맨 앞
 * - 가상 네트워크(Docker, WSL 등)의 주소는 구분할 확실한 방법이 없어 뒤에 함께 둠
 */
fun localAddresses(): List<String> {
    val all = NetworkInterface.networkInterfaces().filter { it.isUp && !it.isLoopback }.toList()
        .flatMap { it.inetAddresses().toList() }
        .filter { it is Inet4Address && !it.isLinkLocalAddress }
        .map { it.hostAddress }
    val main = outgoingAddress()
    return (listOfNotNull(main?.takeIf { it in all }) + all).distinct()
}

/** UDP 의 connect 는 경로만 고르고 아무것도 보내지 않는다. 192.0.2.1 은 문서용 주소이다 */
private fun outgoingAddress(): String? = try {
    DatagramSocket().use {
        it.connect(InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, 1)), 9)
        it.localAddress.hostAddress
    }
} catch (_: Exception) {
    null
}
