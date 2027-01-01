package dev.devhaul.core.pack

import dev.devhaul.core.git.countOwnDays
import java.io.IOException
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.io.path.extension
import kotlin.io.path.name
import kotlin.io.path.readBytes

/**
 * 프로젝트가 필요한지 짐작할 근거. 잴 수 있는 사실만 담는다.
 *
 * @property lines 빈 줄을 뺀 코드의 줄 수. 빌드 설정은 세지 않음
 * @property days 작업한 날. 저장소는 내 커밋이 있는 날, 아니면 코드 파일의 수정 시각에 나오는 날
 * @property other 코드가 아닌 파일의 크기. 문서나 그림이 주인 프로젝트를 빈 것으로 보지 않기 위함
 * @property settings Git 에 없는 비밀 설정이 있음. 실제로 켜 본 프로젝트에 있기 쉬움
 */
data class Evidence(
    val lines: Int,
    val days: Int,
    val other: Long = 0,
    val readme: Boolean = false,
    val deployment: Boolean = false,
    val settings: Boolean = false,
)

/**
 * [1] 근거 모으기. 읽기만 함
 *
 * @param all 프로젝트 안의 파일
 */
internal fun collectEvidence(plan: PackPlan, project: Path, all: List<PackFile>, repository: Boolean): Evidence {
    val files = all.filter { !isByproduct(project.relativize(it.path)) }
    val (code, others) = files.partition { it.path.extension.lowercase() in CODE && !it.path.name.contains(".min.") }
    return Evidence(
        lines = code.sumOf(::countLines),
        days = if (repository) countOwnDays(project) else code.map { day(it.modified) }.distinct().size,
        other = others.sumOf { it.size },
        readme = others.any { it.path.parent == project && it.path.name.lowercase().startsWith("readme") && it.size >= README_SIZE },
        deployment = files.any { isDeployment(project.relativize(it.path)) },
        settings = plan.secrets.any { it.path.startsWith(project) && it.bulk },
    )
}

/** [2] 빈 줄을 뺀 줄 수. 너무 큰 파일은 사람이 쓴 것이 아니라고 봄 */
private fun countLines(file: PackFile): Int {
    if (file.size > MAX_CODE_SIZE) return 0
    val bytes = try {
        file.path.readBytes()
    } catch (e: IOException) {
        return 0
    }
    var lines = 0
    var blank = true
    for (byte in bytes) {
        if (byte == '\n'.code.toByte()) {
            if (!blank) lines++
            blank = true
        } else if (byte > ' '.code || byte < 0) {
            blank = false
        }
    }
    return if (blank) lines else lines + 1
}

private fun day(millis: Long): LocalDate = LocalDate.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())

/** 도구가 만든 것. 어느 프로젝트에나 있어 근거가 되지 않음 */
private fun isByproduct(path: Path): Boolean =
    path.any { it.toString() in BYPRODUCT_FOLDERS } || path.startsWith(Path.of("gradle", "wrapper")) ||
        path.name.startsWith("._") || path.name in BYPRODUCTS || path.extension == "class"

private fun isDeployment(path: Path): Boolean {
    val name = path.name.lowercase()
    return name in DEPLOYMENT || name.startsWith("dockerfile") || COMPOSE.matches(name) || path.startsWith(Path.of(".github", "workflows"))
}

private const val README_SIZE = 1000
private const val MAX_CODE_SIZE = 1024 * 1024
private val BYPRODUCT_FOLDERS = setOf(".git", ".idea", ".gradle", ".vscode", ".kotlin", "out", "dist", ".next", "node_modules", "build", "target", "__pycache__", ".venv", "venv")
private val BYPRODUCTS = setOf(
    ".DS_Store", "gradlew", "gradlew.bat", "mvnw", "mvnw.cmd", "package-lock.json", "yarn.lock", "pnpm-lock.yaml", "poetry.lock", "uv.lock", "Cargo.lock",
)
private val DEPLOYMENT = setOf("vercel.json", "netlify.toml", "fly.toml", "render.yaml", "procfile")
private val COMPOSE = Regex("""(docker-)?compose.*\.ya?ml""")
private val CODE = setOf(
    "java", "kt", "groovy", "scala", "js", "jsx", "mjs", "cjs", "ts", "tsx", "vue", "svelte", "astro", "html", "css", "scss", "sass", "less", "py", "ipynb",
    "go", "rs", "c", "h", "cc", "cpp", "hpp", "cs", "php", "rb", "swift", "m", "dart", "ex", "exs", "lua", "r", "jl", "sql", "http", "graphql", "proto",
    "sh", "bash", "ps1", "bat", "tf", "gd", "tex",
)
