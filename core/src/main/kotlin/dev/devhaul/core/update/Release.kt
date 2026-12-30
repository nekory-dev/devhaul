package dev.devhaul.core.update

import dev.devhaul.core.OperatingSystem
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Path

const val RELEASES = "https://github.com/nekory-dev/devhaul/releases"

private const val TIMEOUT = 15_000

/** 해시 목록은 몇 줄이다. 엉뚱한 응답을 끝없이 읽지 않는다 */
private const val MAX_SIZE = 64 * 1024

/**
 * [1] 최신 릴리즈의 버전
 * - 설치 스크립트가 읽는 것과 같은 해시 목록에서 찾으므로, 이 컴퓨터용 파일이 있는 버전만 알림
 * - 이 컴퓨터용 파일이 없으면 null
 */
fun findLatestVersion(system: OperatingSystem, url: String = "$RELEASES/latest/download"): String? {
    val connection = URI("$url/SHA256SUMS").toURL().openConnection().apply {
        connectTimeout = TIMEOUT
        readTimeout = TIMEOUT
    }
    if (connection is HttpURLConnection && connection.responseCode != 200) {
        throw IOException("HTTP ${connection.responseCode}")
    }
    return versionIn(connection.getInputStream().use { it.readNBytes(MAX_SIZE) }.decodeToString(), system)
}

internal fun versionIn(sums: String, system: OperatingSystem): String? {
    val file = when (system) {
        OperatingSystem.WINDOWS -> """windows-x64\.zip"""
        OperatingSystem.MACOS -> """macos-arm64\.tar\.gz"""
        OperatingSystem.LINUX -> """linux-x64\.tar\.gz"""
    }
    return Regex("""^[0-9a-f]{64} [ *]devhaul-(\d+\.\d+\.\d+)-$file\r?$""", RegexOption.MULTILINE).find(sums)?.groupValues?.get(1)
}

/** [2] 더 새 버전인지. 0.10.0 이 0.9.0 보다 새것이다 */
fun isNewer(version: String, than: String): Boolean = compareValuesBy(numbers(version), numbers(than), { it[0] }, { it[1] }, { it[2] }) > 0

private fun numbers(version: String): List<Int> =
    version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }.let { it + List(3) { 0 } }

/**
 * [3] 설치 스크립트의 설치 폴더
 *
 * @param program 실행 중인 프로그램의 위치
 * @return 압축 파일의 구조와 다르면 null
 */
fun installFolder(program: Path, system: OperatingSystem): Path? {
    val inside = when (system) {
        OperatingSystem.WINDOWS -> Path.of("devhaul.exe")
        OperatingSystem.MACOS -> Path.of("devhaul.app", "Contents", "MacOS", "devhaul")
        OperatingSystem.LINUX -> Path.of("devhaul", "bin", "devhaul")
    }
    return if (program.endsWith(inside)) generateSequence(program) { it.parent }.elementAtOrNull(inside.nameCount) else null
}

/** [4] 설치 스크립트가 설치하는 곳. 스크립트와 같은 환경 변수를 읽는다 */
fun defaultInstallFolder(system: OperatingSystem, environment: Map<String, String> = System.getenv()): Path? {
    environment["DEVHAUL_INSTALL_DIR"]?.takeIf { it.isNotBlank() }?.let { return Path.of(it) }
    return if (system == OperatingSystem.WINDOWS) {
        environment["LOCALAPPDATA"]?.let { Path.of(it, "Programs", "devhaul") }
    } else {
        environment["HOME"]?.let { Path.of(it, ".local", "share", "devhaul") }
    }
}
