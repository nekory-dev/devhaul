package dev.devhaul.cli

import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands
import dev.devhaul.core.OperatingSystem

fun main(args: Array<String>) {
    matchConsoleEncoding()
    val text = messagesFor()
    // 결과를 읽는 프로그램에 방해되지 않게 표준 오류로 알린다
    if (!canReadFileNames()) System.err.println(text.localeWarning)
    Devhaul(text).subcommands(Check(text), Pack(text), Unpack(text), Send(text), Receive(text), Tools(text), Verify(text)).main(args)
}

/**
 * [1] 영문이 아닌 파일 이름을 읽을 수 있는지
 * - Linux 의 Java 는 언어 설정이 UTF-8 이 아니면 이런 이름을 읽지 못함. 서버나 컨테이너에서 생김
 */
internal fun canReadFileNames(
    system: OperatingSystem? = OperatingSystem.detect(),
    encoding: String? = System.getProperty("sun.jnu.encoding"),
): Boolean = system != OperatingSystem.LINUX || encoding.equals("UTF-8", ignoreCase = true)
