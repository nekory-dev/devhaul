package dev.devhaul.core.ai

import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OllamaTest {
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply { start() }
    private val ollama = Ollama("http://127.0.0.1:${server.address.port}", patience = 5_000)
    private var asked = ""

    @AfterEach
    fun stop() = server.stop(0)

    private fun answer(path: String, body: String, status: Int = 200) {
        server.createContext(path) { exchange ->
            asked = exchange.requestBody.readAllBytes().decodeToString()
            if (status == 302) exchange.responseHeaders.add("Location", "http://example.com/")
            val bytes = body.encodeToByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun explain(content: String): String {
        answer("/api/chat", """{"message":{"content":$content}}""")
        return ollama.explain(listOf("npm not found"), "Korean")
    }

    @Test
    fun `시험해 본 모델이 이 컴퓨터에 있을 때만 쓴다`() {
        val states = listOf(
            """{"models":[{"name":"other:1b"},{"name":"$AI_MODEL"}]}""" to ReaderState.READY,
            """{"models":[{"name":"other:1b"}]}""" to ReaderState.NO_MODEL,
            """{"models":[{"name":"$AI_MODEL","remote_host":"https://ollama.com","remote_model":"x"}]}""" to ReaderState.NO_MODEL,
            "[]" to ReaderState.ABSENT,
            "<html>" to ReaderState.ABSENT,
            """{"models":"x"}""" to ReaderState.ABSENT,
        )
        for ((body, state) in states) {
            answer("/api/tags", body)
            assertEquals(state, ollama.state(), body)
            server.removeContext("/api/tags")
        }
        // 다른 곳으로 보내는 응답은 따라가지 않는다
        answer("/api/tags", "", status = 302)
        assertEquals(ReaderState.ABSENT, ollama.state())
        server.stop(0)
        assertEquals(ReaderState.ABSENT, ollama.state())
    }

    @Test
    fun `오류를 주고 설명을 받는다`() {
        assertEquals("npm 이 없다", explain(""""{\"problem\":\"npm 이 없다 \"}""""))
        listOf("npm not found", "Korean", AI_MODEL).forEach { assertContains(asked, it) }
    }

    @Test
    fun `모양이 다른 답은 받지 않는다`() {
        for (content in listOf(""""{\"problem\":\" \"}"""", """"npm"""", "1", "null", """"{}"""", """"{\"problem\":[]}"""")) {
            assertFailsWith<IOException>(content) { explain(content) }
            server.removeContext("/api/chat")
        }
    }
}
