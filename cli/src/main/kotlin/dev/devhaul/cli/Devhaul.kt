package dev.devhaul.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.versionOption
import dev.devhaul.core.OperatingSystem

/** 최상위 명령. 하위 명령은 구현한 것만 등록한다. */
class Devhaul : CliktCommand(name = "devhaul") {
    override val printHelpOnEmptyArgs = true

    init {
        versionOption(version(), message = { "devhaul $it (${OperatingSystem.detect()?.label ?: "지원하지 않는 운영체제"})" })
    }

    override fun help(context: Context) = "개발 환경을 다른 컴퓨터로 안전하게 옮긴다. (개발 중)"

    override fun run() = Unit

    /** [1] 배포본의 버전 조회. IDE 에서 직접 실행하면 dev */
    private fun version() = Devhaul::class.java.`package`.implementationVersion ?: "dev"
}
