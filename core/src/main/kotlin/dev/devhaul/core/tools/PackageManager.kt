package dev.devhaul.core.tools

import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.process.runProcess
import java.io.IOException
import java.time.Duration
import java.util.concurrent.TimeoutException

/** 설치 도구가 제공하는 주 버전과 패키지 이름 */
class Offer(val jdk: Map<Int, String>, val node: Map<Int, String>)

/** 이미 있는 설치 도구. 내려받기와 검증은 모두 여기에 맡긴다. */
interface PackageManager {
    /** 제공하는 것을 조회. 설치하지 않음 */
    fun offer(): Offer

    /**
     * 설치 명령. 이미 있는 것을 지우거나 새 버전으로 바꾸지 않는다
     * - [firstJdk]: 다른 JDK 가 없을 때 기본 `java` 로 삼을 버전. 이미 있으면 null
     */
    fun commands(jdk: Map<Int, String>, node: String?, firstJdk: Int?): List<List<String>>
}

/** [1] 이 컴퓨터의 설치 도구. 지원하지 않으면 null */
fun findPackageManager(system: OperatingSystem? = OperatingSystem.detect()): PackageManager? = when (system) {
    OperatingSystem.WINDOWS -> Winget().takeIf { query(listOf("winget", "--version")) != null }
    OperatingSystem.LINUX -> Apt(root = System.getProperty("user.name") == "root").takeIf { query(listOf("apt-get", "--version")) != null }
    OperatingSystem.MACOS -> Homebrew().takeIf { query(listOf("brew", "--version")) != null }
    else -> null
}

private fun query(command: List<String>): String? = try {
    runProcess(command, Duration.ofSeconds(60)) { environment()["LC_ALL"] = "C" }.takeIf { it.exitCode == 0 }?.output
} catch (e: IOException) {
    null
} catch (e: TimeoutException) {
    null
}

internal class Winget(private val ask: (List<String>) -> String? = ::query) : PackageManager {
    override fun offer(): Offer {
        val jdk = JDK.findAll(search("EclipseAdoptium.Temurin")).associate { it.groupValues[2].toInt() to it.groupValues[1] }
        // 같은 주 버전이 여러 이름으로 있으면 버전을 고정한 이름을 쓴다
        val node = NODE.findAll(search("OpenJS.NodeJS")).map { it.groupValues[2].toInt() to it.groupValues[1] }
            .sortedBy { (_, id) -> id.last().isDigit() }.toMap()
        return Offer(jdk, node)
    }

    private fun search(id: String) = ask(listOf("winget", "search", "--id", id, "--source", "winget", "--disable-interactivity")).orEmpty()

    override fun commands(jdk: Map<Int, String>, node: String?, firstJdk: Int?): List<List<String>> {
        val jdks = jdk.map { (major, id) ->
            // 이 패키지는 기본으로 PATH 와 JAVA_HOME 을 바꾼다. 쓰던 JDK 가 있으면 본체만 설치한다
            val keepDefault = listOf("--custom", "ADDLOCAL=FeatureMain", "--location", "$JDK_FOLDER\\jdk-$major")
            install(id) + if (major == firstJdk) emptyList() else keepDefault
        }
        return jdks + listOfNotNull(node?.let(::install))
    }

    private fun install(id: String) = listOf("winget", "install", "--id", id, "--exact", "--source", "winget", "--no-upgrade")

    private companion object {
        // 표의 제목은 언어마다 다르므로 이름과 버전의 모양으로 찾는다
        val JDK = Regex("""(EclipseAdoptium\.Temurin\.(\d+)\.JDK)\s""")
        val NODE = Regex("""(OpenJS\.NodeJS(?:\.\w+)?)\s+(\d+)\.\d""")
        val JDK_FOLDER = (System.getenv("ProgramFiles") ?: "C:\\Program Files") + "\\Eclipse Adoptium"
    }
}

internal class Apt(private val root: Boolean, private val ask: (List<String>) -> String? = ::query) : PackageManager {
    override fun offer(): Offer {
        val jdk = JDK.findAll(ask(listOf("apt-cache", "search", "--names-only", "^openjdk-[0-9]+-jdk$")).orEmpty())
            .associate { it.groupValues[2].toInt() to it.groupValues[1] }
        val node = NODE.find(ask(listOf("apt-cache", "policy", "nodejs")).orEmpty())?.groupValues?.get(1)?.toInt()
        return Offer(jdk, if (node == null) emptyMap() else mapOf(node to "nodejs"))
    }

    override fun commands(jdk: Map<Int, String>, node: String?, firstJdk: Int?): List<List<String>> {
        // Ubuntu 의 nodejs 에는 npm 이 들어 있지 않다
        val packages = jdk.values + listOfNotNull(node) + if (node == null) emptyList() else listOf("npm")
        val sudo = if (root) emptyList() else listOf("sudo")
        // 더 높은 버전을 설치하면 기본 java 가 그 버전으로 바뀐다. 쓰던 JDK 가 있으면 먼저 고정한다
        val keepDefault = if (jdk.isEmpty() || firstJdk != null) emptyList() else listOf("java", "javac").mapNotNull { name ->
            current(name)?.let { sudo + listOf("update-alternatives", "--set", name, it) }
        }
        return keepDefault + listOf(
            sudo + listOf("apt-get", "update"),
            // 추천 패키지에는 DNS 설정을 바꾸는 것까지 있어 꼭 필요한 것만 설치한다
            sudo + listOf("apt-get", "install", "--yes", "--no-remove", "--no-upgrade", "--no-install-recommends") + packages,
        )
    }

    private fun current(name: String) = ask(listOf("update-alternatives", "--query", name))?.let { CURRENT.find(it) }?.groupValues?.get(1)

    private companion object {
        val JDK = Regex("""(?m)^(openjdk-(\d+)-jdk)\s""")
        val CURRENT = Regex("""(?m)^Value: (/.+)$""")
        val NODE = Regex("""Candidate: (?:\d+:)?(\d+)\.""")
    }
}

internal class Homebrew(private val ask: (List<String>) -> String? = ::query) : PackageManager {
    override fun offer(): Offer {
        val jdk = JDK.findAll(ask(listOf("brew", "search", "--cask", "/^temurin@/")).orEmpty()).associate { it.groupValues[2].toInt() to it.groupValues[1] }
        val node = NODE.findAll(ask(listOf("brew", "search", "--formula", "/^node@/")).orEmpty()).associate { it.groupValues[2].toInt() to it.groupValues[1] }
        val latest = LATEST.find(ask(listOf("brew", "info", "--json=v2", "--formula", "node")).orEmpty())?.groupValues?.get(1)?.toInt()
        return Offer(jdk, if (latest == null) node else node + (latest to "node"))
    }

    // Homebrew 의 JDK 설치는 JAVA_HOME 을 바꾸지 않는다. JAVA_HOME 이 없으면 macOS 가 가장 높은 버전을 쓴다
    override fun commands(jdk: Map<Int, String>, node: String?, firstJdk: Int?): List<List<String>> = buildList {
        // brew 는 설치하면서 이미 있는 것과 그것을 쓰는 다른 프로그램까지 새 버전으로 바꾼다. 그러지 않게 한다
        val install = listOf("env", "HOMEBREW_NO_INSTALL_UPGRADE=1", "HOMEBREW_NO_INSTALLED_DEPENDENTS_CHECK=1", "brew", "install")
        if (jdk.isNotEmpty()) add(install + "--cask" + jdk.values)
        if (node != null) {
            add(install + "--formula" + node)
            // 버전을 고정한 Node.js 는 PATH 에 연결되지 않을 수 있다. 이미 연결되었으면 아무것도 바꾸지 않는다
            if ('@' in node) add(listOf("brew", "link", node))
        }
    }

    private companion object {
        val JDK = Regex("""(?m)^(temurin@(\d+))\b""")
        val NODE = Regex("""(?m)^(node@(\d+))\b""")
        val LATEST = Regex(""""stable"\s*:\s*"(\d+)\.""")
    }
}
