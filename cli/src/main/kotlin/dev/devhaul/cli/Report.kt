package dev.devhaul.cli

import dev.devhaul.core.check.Checkup
import dev.devhaul.core.check.DockerCheckup
import dev.devhaul.core.check.Severity
import java.nio.file.Path

/** 화면에 보여 줄 진단 결과. 사람이 읽는 출력과 JSON 이 함께 쓴다. */
internal class Report(val root: Path, val checkup: Checkup, val docker: DockerCheckup) {
    val nothingFound get() = checkup.repositories.isEmpty() && checkup.projects.isEmpty()

    /** 조사하지 못한 곳이 없는지 */
    val complete
        get() = (checkup.findings.map { it.kind } + docker.findings.map { it.kind }).none { it.severity == Severity.UNKNOWN }
}
