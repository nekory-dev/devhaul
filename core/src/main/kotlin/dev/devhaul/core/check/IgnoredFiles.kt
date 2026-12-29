package dev.devhaul.core.check

import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory

/**
 * [1] Git 이 무시하지만 다시 만들 수 없을지도 모르는 파일 찾기
 * - 아는 이름만 찾으면 개인 메모 같은 폴더를 놓치므로, 다시 만들 수 있는 것을 빼고 모두 알림
 * - 비밀 파일과 안쪽 저장소는 따로 알리므로 제외. 빈 폴더도 제외
 */
internal fun checkIgnoredFiles(repository: Path, ignored: List<String>): List<Finding> {
    val entries = ignored
        .filterNot { isRegenerated(it) || secretKind(it.substringAfterLast('/')) != null }
        .filterNot { it.endsWith("/") && repository.resolve(it).let { dir -> isRepository(dir) || isEmptyTree(dir) } }
        .sorted()
    return if (entries.isEmpty()) emptyList() else listOf(Finding(repository, Problem.IgnoredFiles(entries)))
}

/** [2] 안쪽까지 파일이 하나도 없는지. 열 수 없으면 비어 있다고 하지 않음 */
private fun isEmptyTree(dir: Path): Boolean = try {
    Files.walk(dir).use { paths -> paths.allMatch { it.isDirectory() } }
} catch (e: UncheckedIOException) {
    false
}

/** [3] 빌드, 도구, 운영체제가 다시 만드는 것인지 이름으로 판별 */
internal fun isRegenerated(entry: String): Boolean {
    val parts = entry.lowercase().removeSuffix("/").split('/')
    val name = parts.last()
    return parts.any { it in GENERATED_FOLDERS || it in TOOL_FOLDERS } ||
        name in SYSTEM_FILES || name.startsWith("._") || name.substringAfterLast('.', "") in GENERATED_EXTENSIONS
}

private val TOOL_FOLDERS = setOf(
    "out", "dist", "bin", "obj", "coverage", "logs",
    ".kotlin", ".idea", ".vs", ".next", ".nuxt", ".turbo", ".cache", ".parcel-cache",
    "__pycache__", ".pytest_cache", ".mypy_cache", ".ruff_cache", ".tox",
)
private val SYSTEM_FILES = setOf(".ds_store", "thumbs.db", "desktop.ini", ".eslintcache", "next-env.d.ts")
private val GENERATED_EXTENSIONS = setOf("class", "log", "iml", "pyc", "tsbuildinfo", "swp")
