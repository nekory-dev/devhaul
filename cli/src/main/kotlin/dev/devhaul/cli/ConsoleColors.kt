package dev.devhaul.cli

import dev.devhaul.core.OperatingSystem
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT

private const val STD_OUTPUT = -11
private const val STD_ERROR = -12
private const val VIRTUAL_TERMINAL = 0x0004

/**
 * [1] Windows 의 콘솔이 색 코드를 해석하게 함
 * - Windows Terminal 이 아닌 예전 콘솔은 프로그램이 켜지 않으면 색 코드를 글자 그대로 보여 줌
 * - 출력을 파일이나 다른 프로그램에 넘기면 콘솔이 아니므로 아무것도 바뀌지 않음
 */
internal fun enableConsoleColors() {
    if (OperatingSystem.detect() != OperatingSystem.WINDOWS) return
    try {
        Arena.ofConfined().use { arena ->
            val kernel = SymbolLookup.libraryLookup("kernel32", Arena.global())
            fun function(name: String, type: FunctionDescriptor) =
                Linker.nativeLinker().downcallHandle(kernel.find(name).orElseThrow(), type)

            val handleOf = function("GetStdHandle", FunctionDescriptor.of(ADDRESS, JAVA_INT))
            val modeOf = function("GetConsoleMode", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS))
            val change = function("SetConsoleMode", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT))
            for (output in listOf(STD_OUTPUT, STD_ERROR)) {
                val handle = handleOf.invokeWithArguments(output)
                val mode = arena.allocate(JAVA_INT)
                if (modeOf.invokeWithArguments(handle, mode) as Int != 0) {
                    change.invokeWithArguments(handle, mode.get(JAVA_INT, 0) or VIRTUAL_TERMINAL)
                }
            }
        }
    } catch (_: Throwable) {
        // 색을 못 켜도 진단은 할 수 있어야 한다
    }
}
