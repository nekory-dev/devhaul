package dev.devhaul.cli

import java.nio.file.InvalidPathException
import java.nio.file.Path

/**
 * 사용자가 적은 폴더. 폴더 이름으로 쓸 수 없으면 null
 * - `~` 는 홈 폴더로 바꾼다. 셸을 거치지 않아 직접 해야 한다
 * - `E:` 는 `E:\` 로 읽는다. 그대로 쓰면 Windows 는 그 드라이브에서 마지막으로 있던 폴더로 여긴다
 */
internal fun typedFolder(typed: String, current: Path = Path.of("").toAbsolutePath()): Path? {
    val answer = typed.trim().trim('"', '\'')
    return try {
        when {
            answer == "~" || answer.startsWith("~/") || answer.startsWith("~\\") -> Path.of(System.getProperty("user.home"), answer.drop(1))
            DRIVE.matches(answer) && current.fileSystem.separator == "\\" -> Path.of("$answer\\")
            else -> current.resolve(answer)
        }
    } catch (e: InvalidPathException) {
        null
    }
}

private val DRIVE = Regex("[A-Za-z]:")
