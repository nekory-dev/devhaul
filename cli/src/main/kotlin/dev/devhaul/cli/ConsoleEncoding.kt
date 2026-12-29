package dev.devhaul.cli

import dev.devhaul.core.OperatingSystem
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.PrintStream
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout
import java.nio.charset.Charset

/**
 * [1] 출력을 터미널의 인코딩에 맞춤
 * - Windows 의 Java 는 결과를 파일이나 다른 프로그램에 넘길 때 터미널이 아니라 Windows 의 기본 인코딩을 씀
 * - PowerShell 은 넘겨받은 결과를 터미널의 인코딩으로 읽으므로, 둘이 다르면 한글이 깨짐
 */
internal fun matchConsoleEncoding() {
    if (OperatingSystem.detect() != OperatingSystem.WINDOWS) return
    val out = usesSystemDefault("stdout.encoding")
    val err = usesSystemDefault("stderr.encoding")
    if (!out && !err) return
    val charset = consoleCodePage()?.let(::charsetOf) ?: return
    if (out) System.setOut(PrintStream(FileOutputStream(FileDescriptor.out), true, charset))
    if (err) System.setErr(PrintStream(FileOutputStream(FileDescriptor.err), true, charset))
}

/** [2] 기본 인코딩과 다르면 이미 터미널에 맞췄거나 실행할 때 직접 지정한 것이므로 바꾸지 않음 */
private fun usesSystemDefault(property: String) = System.getProperty(property) == System.getProperty("native.encoding")

/** [3] Windows 의 코드 페이지 번호에 맞는 인코딩. 949 는 Java 에서 cp949 가 아니라 ms949 가 맞음 */
internal fun charsetOf(codePage: Int): Charset? {
    if (codePage == 65001) return Charsets.UTF_8
    return listOf("ms$codePage", "windows-$codePage", "cp$codePage")
        .firstOrNull(Charset::isSupported)
        ?.let(Charset::forName)
}

/** [4] 연결된 터미널의 출력 코드 페이지. 터미널이 없거나 알 수 없으면 null */
private fun consoleCodePage(): Int? = try {
    val function = SymbolLookup.libraryLookup("kernel32", Arena.global()).find("GetConsoleOutputCP").orElseThrow()
    val call = Linker.nativeLinker().downcallHandle(function, FunctionDescriptor.of(ValueLayout.JAVA_INT))
    (call.invokeWithArguments() as Int).takeIf { it != 0 }
} catch (_: Throwable) {
    // 인코딩을 못 알아내도 진단은 할 수 있어야 한다
    null
}
