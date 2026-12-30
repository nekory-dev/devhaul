package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.versionOption
import dev.devhaul.core.OperatingSystem

/** 최상위 명령. 하위 명령은 구현한 것만 등록한다. */
class Devhaul(private val text: Messages) : CliktCommand(name = "devhaul") {
    override val invokeWithoutSubcommand = true

    init {
        versionOption(devhaulVersion(), message = { "devhaul $it (${OperatingSystem.detect()?.label ?: text.unsupportedSystem})" })
    }

    override fun help(context: Context) = text.appHelp

    /** 명령 없이 실행하면 설치된 것을 알리고 다음에 할 일을 보여 준다 */
    override fun run() {
        if (currentContext.invokedSubcommand == null) echo(text.installed)
    }
}

/** [1] 배포본의 버전 조회. IDE 에서 직접 실행하면 dev */
internal fun devhaulVersion() = Devhaul::class.java.`package`.implementationVersion ?: "dev"
