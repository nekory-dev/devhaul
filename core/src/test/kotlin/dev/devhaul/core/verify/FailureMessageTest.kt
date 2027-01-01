package dev.devhaul.core.verify

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FailureMessageTest {
    private fun gradle(vararg lines: String) =
        "> Task :compileJava FAILED\n\nFAILURE: Build failed with an exception.\n\n* What went wrong:\n${lines.joinToString("\n")}\n\n* Try:\n> Run with --info\n\nBUILD FAILED in 1s\n"

    @Test
    fun `도구마다 까닭을 적는 자리에서 꺼낸다`() {
        val missing = listOf("A problem occurred evaluating root project 'shop'.", "/work/shop/keystore.properties (No such file or directory)")
        assertEquals(missing, findMessage(gradle(missing[0], "> ${missing[1]}"), Step.BUILD))
        assertEquals(missing, findMessage(gradle(missing[0], "\u001B[31m> ${missing[1]}\u001B[0m").replace("\n", "\r\n"), Step.BUILD))

        val maven = "[INFO] Building shop\n[ERROR] Non-resolvable parent POM\n[ERROR] \n[ERROR] To see the full stack trace of the errors, re-run\n[ERROR] For more information"
        assertEquals(listOf("Non-resolvable parent POM"), findMessage(maven, Step.BUILD))

        val spring = "INFO log\n***************************\nAPPLICATION FAILED TO START\n***************************\n\nDescription:\n\nWeb server failed to start. Port 8080 was already in use.\n\nAction:\n\nStop it.\n"
        assertEquals(listOf("Web server failed to start. Port 8080 was already in use."), findMessage(spring, Step.START))

        val wrapper = "Error: Could not find or load main class org.gradle.wrapper.GradleWrapperMain\nCaused by: java.lang.ClassNotFoundException: x\n\tat java.base/A.b(C.java:1)\n"
        assertEquals(2, findMessage(wrapper, Step.BUILD).size)
        assertEquals(emptyList(), findMessage("", Step.BUILD))
    }

    @Test
    fun `앱의 기록은 오류가 아니면 꺼내지 않고 길면 안쪽의 까닭을 남긴다`() {
        assertEquals(emptyList(), findMessage("user kim logged in\nbye", Step.START))
        val long = findMessage(gradle(*Array(20) { "cause $it" }), Step.BUILD)
        assertEquals(listOf("cause 0", "cause 15", "cause 19"), listOf(long.first(), long[1], long.last()))
    }

    @Test
    fun `비밀로 보이는 값을 가리고 나머지는 그대로 둔다`() {
        val secret = "hunter2fake"
        val lines = listOf(
            "Could not GET 'https://kim:$secret@repo.example.com/a.pom'",
            "Could not GET 'https://repo.example.com/a.pom?sig=$secret'",
            "db.password=$secret", "\"apiKey\": \"$secret\"", "NEXUS_TOKEN: $secret", "Authorization: Bearer $secret",
            "key ghp_${secret}0123456789abcdef", "value A1b2${"xY3z".repeat(8)}$secret",
        )
        for (line in lines) hideSecrets(line).let { assertFalse(secret in it, it); assertTrue("***" in it, it) }
        val harmless = listOf(
            "Could not get unknown property 'nexusPassword' for Credentials [username: null] of type org.gradle.internal.credentials.DefaultPasswordCredentials_Decorated.",
            "Could not GET 'https://repo.example.com/com/acme/billing-client-2.1.pom'. Received status code 401 from server: Unauthorized",
            "Basic authentication is required",
            "Could not resolve placeholder 'JWT_SECRET' in value",
        )
        harmless.forEach { assertEquals(it, hideSecrets(it)) }
    }

    @Test
    fun `실행하지 못한 프로그램과 빠진 래퍼 파일을 알아낸다`() {
        val output = "> A problem occurred starting process 'command 'npm''\nCannot run program \"git\": error=2"
        assertEquals(listOf(Cause(CauseKind.PROGRAM, listOf("npm", "git"))), findCauses(output))
        assertEquals(listOf(Cause(CauseKind.WRAPPER)), findCauses("Caused by: java.lang.ClassNotFoundException: org.gradle.wrapper.GradleWrapperMain"))
    }

    @Test
    fun `로그인이 없어서 못 받은 것을 네트워크 탓이라고 하지 않는다`() {
        val output = "Could not resolve all files for configuration ':a'.\n> Received status code 401 from server: Unauthorized"
        assertEquals(emptyList(), findCauses(output))
    }
}
