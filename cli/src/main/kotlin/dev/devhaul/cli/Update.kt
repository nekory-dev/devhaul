package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.update.RELEASES
import dev.devhaul.core.update.defaultInstallFolder
import dev.devhaul.core.update.findLatestVersion
import dev.devhaul.core.update.installFolder
import dev.devhaul.core.update.isNewer
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** 이 컴퓨터에 설치된 devhaul 과 릴리즈. 시험에서는 가짜로 바꾼다. */
open class Installation(private val system: OperatingSystem? = OperatingSystem.detect()) {
    open val version: String get() = devhaulVersion()

    /** 설치 스크립트로 설치한 폴더. 압축을 직접 풀었거나 개발 중이면 null */
    open fun folder(): Path? {
        if (system == null) return null
        // jpackage 로 만든 프로그램에만 있다
        val program = System.getProperty("jpackage.app-path") ?: return null
        return try {
            installFolder(Path.of(program).toRealPath(), system)?.takeIf { it == defaultInstallFolder(system)?.toRealPath() }
        } catch (_: IOException) {
            null
        }
    }

    open fun latest(): String? = system?.let { findLatestVersion(it, System.getenv("DEVHAUL_DOWNLOAD_URL") ?: "$RELEASES/latest/download") }

    /** @return 끝난 코드. 새 창에서 이어서 하면 null */
    open fun install(folder: Path, text: UpdateMessages, unattended: Boolean): Int? =
        if (system == OperatingSystem.WINDOWS) installInWindow(folder, text, unattended) else installHere(folder)
}

/** devhaul 자신을 최신 릴리즈로 바꾼다. 내려받기와 교체는 함께 들어 있는 설치 스크립트가 한다. */
class Update(
    messages: Messages,
    private val input: UserInput = ConsoleInput,
    private val installation: Installation = Installation(),
) : CliktCommand(name = "update") {
    private val text = messages.update

    private val yes by option("--yes", help = text.yesHelp).flag()

    override fun help(context: Context) = text.help

    override fun run() {
        val page = "$RELEASES/latest"
        val latest = try {
            installation.latest() ?: fail(text.notOffered(page))
        } catch (e: IOException) {
            fail(text.cannotCheck(printable(e.message ?: e.javaClass.simpleName), page))
        }
        if (!isNewer(latest, than = installation.version)) {
            echo(text.upToDate(installation.version))
            return
        }
        echo(text.versions(installation.version, latest, "$RELEASES/tag/v$latest"))
        val folder = installation.folder() ?: fail(text.installedByHand(page))
        if (!yes) {
            if (!input.interactive) fail(text.confirmNeeded)
            if (input.line(text.confirm)?.trim()?.lowercase() !in listOf("y", "yes")) {
                echo(text.cancelled)
                return
            }
        }
        val exitCode = try {
            installation.install(folder, text, unattended = yes)
        } catch (e: IOException) {
            fail(text.cannotStart(printable(e.message ?: e.javaClass.simpleName), page))
        }
        when (exitCode) {
            null -> echo(text.continuesInWindow)
            0 -> Unit
            else -> throw ProgramResult(1)
        }
    }

    private fun fail(message: String): Nothing {
        echo(message, err = true)
        throw ProgramResult(1)
    }
}

/** [1] Linux 와 macOS. 실행 중에도 바꿀 수 있어 같은 화면에서 끝낸다 */
private fun installHere(folder: Path): Int {
    val work = Files.createTempDirectory("devhaul-update")
    val script = work.resolve("install.sh")
    try {
        Files.write(script, resource("install.sh"))
        return ProcessBuilder("sh", script.toString()).inheritIO().apply { settings(folder) }.start().waitFor()
    } finally {
        Files.deleteIfExists(script)
        Files.deleteIfExists(work)
    }
}

/**
 * [2] Windows. 실행 중인 프로그램은 바꿀 수 없어, 새 창의 스크립트가 devhaul 이 끝나기를 기다렸다가 바꾼다
 * - 스크립트의 폴더는 스크립트가 끝나면서 지움
 */
private fun installInWindow(folder: Path, text: UpdateMessages, unattended: Boolean): Int? {
    val work = Files.createTempDirectory("devhaul-update")
    Files.write(work.resolve("install.ps1"), resource("install.ps1"))
    // Windows PowerShell 은 BOM 이 있어야 UTF-8 로 읽는다
    Files.writeString(work.resolve("update.ps1"), "\uFEFF" + windowScript(text, unattended))
    // 경로에 든 특수 문자를 cmd 가 해석하지 않게 이름만 넘긴다
    ProcessBuilder("cmd.exe", "/c", "start", "devhaul update", "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", "update.ps1")
        .directory(work.toFile())
        .apply { settings(folder) }
        .start()
    return null
}

/**
 * [3] 설치 스크립트에 넘길 설정
 * - 설치할 곳을 그대로 두고, 사용자가 바꿔 둔 PATH 도 건드리지 않음
 * - jpackage 의 실행 파일은 자신이 넣은 환경 변수가 있으면 인자를 Java 에 넘김. 지우지 않으면 새 버전의 `--version` 이 Java 의 버전을 보여 줌
 */
private fun ProcessBuilder.settings(folder: Path) {
    environment()["DEVHAUL_INSTALL_DIR"] = folder.toString()
    environment()["DEVHAUL_NO_MODIFY_PATH"] = "1"
    environment().keys.removeIf { it.startsWith("_JPACKAGE") }
}

internal fun windowScript(text: UpdateMessages, unattended: Boolean): String {
    fun quote(message: String) = "'" + message.replace("'", "''") + "'"
    val onFailure = if (unattended) "Start-Sleep -Seconds 10" else "Read-Host ${quote(text.pressEnter)} | Out-Null"
    return """
        Write-Host ${quote(text.waitingForExit)}
        ${'$'}exe = Join-Path ${'$'}env:DEVHAUL_INSTALL_DIR 'devhaul.exe'
        Get-Process devhaul -ErrorAction SilentlyContinue | Where-Object { ${'$'}_.Path -eq ${'$'}exe } | Wait-Process -Timeout 30 -ErrorAction SilentlyContinue
        try {
            & .\install.ps1
            Write-Host ''
            Write-Host ${quote(text.closing)}
            Start-Sleep -Seconds 5
        } catch {
            Write-Host "${'$'}_" -ForegroundColor Red
            $onFailure
        }
        ${'$'}work = ${'$'}PSScriptRoot
        Set-Location ${'$'}env:TEMP
        [Environment]::CurrentDirectory = ${'$'}env:TEMP
        Remove-Item -LiteralPath ${'$'}work -Recurse -Force -ErrorAction SilentlyContinue
    """.trimIndent().replace("\n", "\r\n") + "\r\n"
}

private fun resource(name: String): ByteArray =
    Update::class.java.getResourceAsStream("/$name")?.use { it.readBytes() } ?: throw IOException(name)
