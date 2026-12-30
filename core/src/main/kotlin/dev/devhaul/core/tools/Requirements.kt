package dev.devhaul.core.tools

import dev.devhaul.core.check.GENERATED_FOLDERS
import dev.devhaul.core.check.isJunction
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.name
import kotlin.io.path.readText

enum class Tool { JDK, NODE }

/** 필요한 주 버전. 21.0.2 는 21, 1.8 은 8 로 본다 */
sealed interface VersionNeed {
    fun accepts(major: Int): Boolean

    /** 도구는 필요하지만 버전이 적혀 있지 않거나 읽을 수 없음 */
    data object Unknown : VersionNeed {
        override fun accepts(major: Int) = true
    }

    data class Exactly(val major: Int) : VersionNeed {
        override fun accepts(major: Int) = major == this.major
    }

    data class AtLeast(val major: Int) : VersionNeed {
        override fun accepts(major: Int) = major >= this.major
    }

    /** `^20 || >=22` 처럼 npm 형식으로 적힌 범위 */
    data class Range(val text: String, private val accepted: (Int) -> Boolean) : VersionNeed {
        override fun accepts(major: Int) = accepted(major)
        override fun equals(other: Any?) = other is Range && other.text == text
        override fun hashCode() = text.hashCode()
    }
}

/** @property automatic 없으면 빌드 도구가 알아서 내려받는지 */
data class Requirement(val tool: Tool, val version: VersionNeed, val automatic: Boolean = false)

/**
 * [1] 프로젝트가 요구하는 도구
 * - 빌드 파일을 실행하지 않고 글자만 읽음. 변수로 적은 버전은 [VersionNeed.Unknown]
 * - 하위 모듈도 봄. 버전이 하나라도 적혀 있으면 적혀 있지 않은 모듈은 무시
 */
fun findRequirements(project: Path): Set<Requirement> {
    val found = mutableSetOf<Requirement>()
    var gradleDownloads = false
    Files.walkFileTree(project, object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes) =
            if (dir != project && (isJunction(attrs) || dir.name in GENERATED_FOLDERS || dir.name == ".git")) {
                FileVisitResult.SKIP_SUBTREE
            } else {
                FileVisitResult.CONTINUE
            }

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            if (!attrs.isRegularFile || file.name !in READERS && file.name !in GRADLE_SETTINGS || attrs.size() > MAX_SIZE) return FileVisitResult.CONTINUE
            val text = try {
                file.readText()
            } catch (e: IOException) {
                return FileVisitResult.CONTINUE
            }
            if (file.name in GRADLE_SETTINGS && "foojay-resolver" in withoutComments(text)) gradleDownloads = true
            READERS[file.name]?.let { found += it(text) }
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE

        override fun postVisitDirectory(dir: Path, exc: IOException?) = FileVisitResult.CONTINUE
    })
    return found.groupBy { it.tool }.values
        .flatMap { needs -> needs.filter { it.version != VersionNeed.Unknown }.ifEmpty { needs } }
        // Gradle 이 내려받는 것은 toolchain 으로 정확히 정한 JDK 뿐이다
        .map { if (gradleDownloads && it.tool == Tool.JDK && it.version is VersionNeed.Exactly) it.copy(automatic = true) else it }
        .toSet()
}

/** 이보다 크면 사람이 쓴 설정 파일이 아니다 */
private const val MAX_SIZE = 1L shl 20

private val GRADLE_SETTINGS = setOf("settings.gradle", "settings.gradle.kts")

private val READERS: Map<String, (String) -> List<Requirement>> = mapOf(
    "build.gradle" to ::readGradle,
    "build.gradle.kts" to ::readGradle,
    "pom.xml" to ::readMaven,
    ".java-version" to { text -> exact(Tool.JDK, text) },
    ".sdkmanrc" to { text -> readLines(text, Tool.JDK, "java=") },
    ".nvmrc" to { text -> exact(Tool.NODE, text) },
    ".node-version" to { text -> exact(Tool.NODE, text) },
    ".tool-versions" to { text -> readLines(text, Tool.JDK, "java ") + readLines(text, Tool.NODE, "nodejs ") + readLines(text, Tool.NODE, "node ") },
    "package.json" to ::readPackageJson,
)

private val TOOLCHAIN = Regex("""(?:JavaLanguageVersion\.of|jvmToolchain)\(\s*["']?(\d+)["']?\s*\)""")
private val COMPATIBILITY = Regex("""(?:source|target)Compatibility\s*=?\s*(?:JavaVersion\.(?:VERSION_|toVersion\())?["']?((?:1[._])?\d+)""")
private val MAVEN = Regex("""<(?:java\.version|maven\.compiler\.(?:release|source|target)|release)>\s*((?:1\.)?\d+)\s*</""")

private fun readGradle(text: String): List<Requirement> {
    val code = withoutComments(text)
    val exact = TOOLCHAIN.findAll(code).map { VersionNeed.Exactly(it.groupValues[1].toInt()) }.toList()
    val needs = exact.ifEmpty { listOfNotNull(COMPATIBILITY.findAll(code).mapNotNull { major(it.groupValues[1]) }.maxOrNull()?.let(VersionNeed::AtLeast)) }
    return needs.ifEmpty { listOf(VersionNeed.Unknown) }.map { Requirement(Tool.JDK, it) }
}

private fun readMaven(text: String): List<Requirement> {
    val version = MAVEN.findAll(text.replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")).mapNotNull { major(it.groupValues[1]) }.maxOrNull()
    return listOf(Requirement(Tool.JDK, version?.let(VersionNeed::AtLeast) ?: VersionNeed.Unknown))
}

private fun readPackageJson(text: String): List<Requirement> {
    val json = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (e: SerializationException) {
        null
    }
    fun value(section: String) = ((json?.get(section) as? JsonObject)?.get("node") as? JsonPrimitive)?.content
    val need = value("volta")?.let(::major)?.let(VersionNeed::Exactly) ?: value("engines")?.let(::parseRange) ?: VersionNeed.Unknown
    return listOf(Requirement(Tool.NODE, need))
}

private fun exact(tool: Tool, text: String): List<Requirement> {
    val line = text.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return emptyList()
    return listOf(Requirement(tool, major(line)?.let(VersionNeed::Exactly) ?: VersionNeed.Unknown))
}

private fun readLines(text: String, tool: Tool, prefix: String): List<Requirement> =
    text.lines().map { it.trim() }.filter { it.startsWith(prefix) }.flatMap { exact(tool, it.removePrefix(prefix)) }

private fun withoutComments(text: String) =
    text.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("""(?m)(^|\s)//.*$"""), "")

/** [2] 주 버전. `temurin-21.0.2` 는 21, `v20.1` 은 20, `1.8` 은 8. `lts/iron` 처럼 숫자가 없으면 null */
internal fun major(text: String): Int? {
    val match = Regex("""(?:^|[-\s])v?(\d{1,3})(?:[._](\d+))?""").find(text.trim()) ?: return null
    val (first, second) = match.destructured
    return if (first == "1" && second.isNotEmpty()) second.toIntOrNull() else first.toInt()
}

/**
 * [3] npm 형식의 버전 범위. 주 버전만 비교
 * - 읽을 수 없는 모양이면 [VersionNeed.Unknown]. 틀린 답보다 모른다고 하는 편이 낫다
 */
internal fun parseRange(text: String): VersionNeed {
    val alternatives = text.split("||").map { part ->
        val hyphen = Regex("""^\s*v?(\d+)[\d.]*\s+-\s+v?(\d+)[\d.]*\s*$""").matchEntire(part)
        val conditions = if (hyphen != null) {
            listOf(">=" to hyphen.groupValues[1].toInt(), "<=" to hyphen.groupValues[2].toInt())
        } else {
            val tokens = part.replace(Regex("""([<>=^~])\s+"""), "$1").trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
            tokens.filter { it != "*" && it != "x" }.map { token ->
                val match = Regex("""([<>]=?|[=^~])?v?(\d+)((?:\.[\dx*]+)*)""").matchEntire(token) ?: return VersionNeed.Unknown
                val (operator, major, rest) = match.destructured
                // <21.5 는 21 도 받지만 <21 과 <21.0.0 은 받지 않는다
                val operation = if (operator == "<" && rest.any { it in '1'..'9' }) "<=" else operator
                operation to major.toInt()
            }
        }
        conditions
    }
    return VersionNeed.Range(text.trim()) { version ->
        alternatives.any { conditions ->
            conditions.all { (operator, major) ->
                when (operator) {
                    ">=" -> version >= major
                    ">" -> version >= major
                    "<=" -> version <= major
                    "<" -> version < major
                    else -> version == major
                }
            }
        }
    }
}
