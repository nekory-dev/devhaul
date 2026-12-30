package dev.devhaul.core.check

import dev.devhaul.core.OperatingSystem
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.name

/**
 * [1] 사용자의 프로젝트가 아니라 앱이 쓰는 폴더
 * - 앱의 데이터와 임시 폴더. 앱이 만든 저장소와 프로젝트가 많아 결과를 묻히게 함
 * - 이 폴더나 그 안쪽을 직접 지정하면 조사함
 */
internal fun systemFolders(
    home: Path = Path.of(System.getProperty("user.home")),
    temp: Path = Path.of(System.getProperty("java.io.tmpdir")),
    system: OperatingSystem? = OperatingSystem.detect(),
): Set<Path> {
    val appData = when (system) {
        OperatingSystem.WINDOWS -> home.resolve("AppData")
        OperatingSystem.MACOS -> home.resolve("Library")
        else -> home.resolve(".cache")
    }
    return listOf(appData, temp).mapNotNull(::realPath).toSet()
}

private fun realPath(path: Path): Path? = try {
    path.toRealPath()
} catch (_: IOException) {
    null
}

/**
 * [2] 설치된 프로그램의 폴더인지
 * - 제거 프로그램, JetBrains 의 `product-info.json`, macOS 의 `.app` 으로 알아봄
 * - 프로그램에는 플러그인과 라이브러리의 빌드 파일이 수십 개씩 들어 있음
 */
internal fun isInstalledProgram(dir: Path): Boolean {
    if (dir.name.endsWith(".app") && dir.resolve("Contents").exists()) return true
    if (dir.resolve("product-info.json").exists()) return true
    return try {
        Files.newDirectoryStream(dir, "*.exe").use { files -> files.any { UNINSTALLER.matches(it.name) } }
    } catch (_: IOException) {
        false
    }
}

private val UNINSTALLER = Regex("""unins(\d+|tall|taller)\.exe""", RegexOption.IGNORE_CASE)
