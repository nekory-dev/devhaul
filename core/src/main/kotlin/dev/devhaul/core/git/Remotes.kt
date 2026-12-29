package dev.devhaul.core.git

import java.nio.file.Path

/** 원격 저장소의 위치. 주소에는 토큰이 들어 있을 수 있어 밖으로 내보내지 않는다. */
enum class RemoteLocation {
    /** 주소가 있는 원격이 없음 */
    NONE,

    /** 원격이 모두 폴더. 같은 컴퓨터에 있으면 함께 잃는다 */
    FOLDER_ONLY,

    /** 네트워크 너머의 원격이 하나 이상 있음 */
    NETWORK,
}

/**
 * [1] 원격 저장소의 위치 조사
 * - `git remote` 는 주소 없이 설정만 있는 원격도 보여 주므로 주소를 직접 읽음
 */
fun findRemoteLocation(repository: Path): RemoteLocation {
    val urls = GitCommand(repository)
        .lines("config", "--get-regexp", "^remote\\..*\\.url$", emptyExitCode = 1)
        .map { it.substringAfter(".url", "").trim() }
        .filter { it.isNotEmpty() }
    return when {
        urls.isEmpty() -> RemoteLocation.NONE
        urls.all(::isFolder) -> RemoteLocation.FOLDER_ONLY
        else -> RemoteLocation.NETWORK
    }
}

/**
 * [2] 원격 주소가 폴더인지 판별
 * - `git@host:path` 는 네트워크, `C:\path` 와 `C:/path` 는 폴더
 * - `\\server\share` 는 네트워크
 */
internal fun isFolder(url: String): Boolean = when {
    url.startsWith("file://", ignoreCase = true) -> true
    "://" in url -> false
    url.startsWith("\\\\") || url.startsWith("//") -> false
    WINDOWS_DRIVE.containsMatchIn(url) -> true
    else -> ':' !in url.substringBefore('/')
}

private val WINDOWS_DRIVE = Regex("""^[A-Za-z]:[\\/]""")
