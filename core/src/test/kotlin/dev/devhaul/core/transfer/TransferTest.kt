package dev.devhaul.core.transfer

import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransferTest {
    @TempDir
    lateinit var temp: Path

    private val receipt = "a".repeat(RECEIPT_LENGTH)
    private val content = Random(1).nextBytes(300_000)
    private val events = CopyOnWriteArrayList<SendEvent>()
    private val local = "127.0.0.1"

    private fun sender() = BundleSender(temp.resolve("bundle").apply { writeBytes(content) }, receipt, 0, InetAddress.getLoopbackAddress()) { event, _ -> events.add(event) }

    private fun waitFor(condition: () -> Boolean) {
        repeat(200) { if (condition()) return else Thread.sleep(50) }
        error("시간 안에 끝나지 않음")
    }

    @Test
    fun `코드는 단어 6개이고 적는 방식이 달라도 읽는다`() {
        val code = newTransferCode()
        assertEquals(6, code.split("-").size)
        assertNotEquals(code, newTransferCode())
        assertEquals(TypedCode.Valid(code), parseTransferCode("  " + code.uppercase().replace("-", "  ") + "\n"))
        assertEquals(TypedCode.Invalid(listOf("abandom", "한글")), parseTransferCode("abandom ability 한글 able about above"))
        assertEquals(TypedCode.Invalid(emptyList()), parseTransferCode("ability able about"))
    }

    @Test
    fun `받은 내용이 같고 영수증을 보내야 끝난다`() = sender().use { sender ->
        val file = temp.resolve("received")
        connectToSender(local, sender.port).use { connection ->
            assertEquals(content.size.toLong(), connection.size)
            var last = 0L
            connection.download(file) { last = it }
            assertEquals(connection.size, last)
            assertContentEquals(content, file.readBytes())
            assertTrue(connection.confirm(receipt))
        }
        assertTrue(sender.awaitReceived(Duration.ofSeconds(10)))
        assertEquals(listOf(SendEvent.STARTED), events)
    }

    @Test
    fun `끊기거나 영수증이 틀리면 계속 기다리고 다시 보낸다`() = sender().use { sender ->
        connectToSender(local, sender.port).close()
        waitFor { SendEvent.INTERRUPTED in events }
        connectToSender(local, sender.port).use {
            it.download(temp.resolve("first"))
            it.confirm("b".repeat(RECEIPT_LENGTH))
            waitFor { events.count { event -> event == SendEvent.INTERRUPTED } == 2 }
        }
        assertFalse(sender.awaitReceived(Duration.ZERO))
        connectToSender(local, sender.port).use {
            it.download(temp.resolve("second"))
            it.confirm(receipt)
        }
        assertTrue(sender.awaitReceived(Duration.ofSeconds(10)))
    }

    @Test
    fun `devhaul 이 아닌 프로그램에는 아무것도 보내지 않는다`() = sender().use { sender ->
        Socket(local, sender.port).use {
            it.getOutputStream().write("GET / HTTP/1.1\r\nHost: a\r\n\r\n".toByteArray())
            it.shutdownOutput()
            val answer = try {
                it.getInputStream().readAllBytes().size
            } catch (_: IOException) {
                0
            }
            assertEquals(0, answer)
        }
        assertTrue(events.isEmpty())
    }

    @Test
    fun `접속한 곳이 devhaul 이 아니거나 도중에 끊기면 알아낸다`() {
        ServerSocket().use { server ->
            server.bind(InetSocketAddress(local, 0))
            val answers = listOf("HTTP/1.1 400 Bad Request\r\n\r\n".toByteArray(), HELLO + byteArrayOf(0, 0, 0, 0, 0, 0, 0, 9) + ByteArray(3), HELLO + ByteArray(8) { -1 })
            thread(isDaemon = true) {
                answers.forEach { answer ->
                    server.accept().use {
                        it.getInputStream().readNBytes(HELLO.size)
                        it.getOutputStream().write(answer)
                    }
                }
            }
            assertThrows<NotSenderException> { connectToSender(local, server.localPort) }
            connectToSender(local, server.localPort).use { assertThrows<IOException> { it.download(temp.resolve("cut")) } }
            assertThrows<NotSenderException> { connectToSender(local, server.localPort) }
        }
    }

    @Test
    fun `주소를 읽고 이 컴퓨터의 주소를 찾는다`() {
        assertEquals("192.168.0.12" to DEFAULT_PORT, parseAddress(" 192.168.0.12 "))
        assertEquals("my-pc.local" to 4000, parseAddress("my-pc.local:4000"))
        listOf("", "192.168.0.12:0", "192.168.0.12:99999", "a b", "http://a").forEach { assertNull(parseAddress(it), it) }
        localAddresses().forEach { assertIs<Pair<String, Int>>(parseAddress(it)) }
        assertFalse(local in localAddresses())
    }

    @Test
    fun `임시 폴더는 닫으면 지우고 용량이 부족하면 만들지 않는다`() {
        val folder = WorkFolder.create(1)!!
        folder.path.resolve("a").writeBytes(content)
        folder.close()
        assertFalse(folder.path.exists())
        assertNull(WorkFolder.create(Long.MAX_VALUE))
    }
}
