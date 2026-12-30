package dev.devhaul.cli

import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.check.FindingKind
import dev.devhaul.core.check.Problem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.relativeTo

/** 필드를 없애거나 뜻을 바꾸면 올린다. 필드를 더할 때는 올리지 않는다 */
private const val FORMAT_VERSION = 1

private val json = Json { prettyPrint = true }

/**
 * [1] 다른 프로그램이 읽는 결과
 * - 화면의 언어와 관계없이 같은 값
 * - 조사한 폴더의 전체 경로에는 사용자 이름이 있어 넣지 않음. 경로는 그 폴더 기준이고 구분자는 `/`
 */
internal fun renderJson(report: Report, version: String): String {
    val document = buildJsonObject {
        put("formatVersion", FORMAT_VERSION)
        put("devhaulVersion", version)
        put("os", OperatingSystem.detect()?.name?.lowercase())
        put("complete", report.complete)
        put("repositories", report.checkup.repositories.size)
        put("projectsWithoutGit", report.checkup.projects.size)
        put("dockerInstalled", report.docker.installed)
        putJsonArray("findings") {
            report.checkup.findings.forEach {
                addJsonObject {
                    put("source", "files")
                    put("path", it.path.relativeTo(report.root).invariantSeparatorsPathString.ifEmpty { "." })
                    problem(it.kind, it.problem)
                }
            }
            report.docker.findings.forEach {
                addJsonObject {
                    put("source", "docker")
                    put("name", it.name)
                    problem(it.kind, it.problem)
                }
            }
        }
        putJsonArray("skipped") { report.checkup.skipped.forEach { add(it.relativeTo(report.root).invariantSeparatorsPathString) } }
        putJsonArray("notChecked") { NOT_CHECKED.forEach { add(it) } }
    }
    return escapeNonAscii(json.encodeToString(JsonObject.serializer(), document))
}

private fun JsonObjectBuilder.problem(kind: FindingKind, problem: Problem) {
    put("severity", kind.severity.name.lowercase())
    put("kind", kind.name.lowercase())
    putJsonObject("details") { details(problem) }
}

private fun JsonObjectBuilder.details(problem: Problem) {
    when (problem) {
        is Problem.NoRemote -> put("commits", problem.commits)
        is Problem.Unpushed -> {
            put("commits", problem.commits.count)
            put("branches", strings(problem.commits.branches))
            put("detachedHead", problem.commits.detachedHead)
        }
        is Problem.Uncommitted -> {
            put("modified", problem.changes.modified)
            put("untracked", problem.changes.untracked)
        }
        is Problem.Stash -> put("count", problem.count)
        is Problem.LocalDatabase -> {
            put("database", problem.database)
            put("running", problem.running)
            put("volumes", strings(problem.volumes))
            put("unnamedVolumes", problem.unnamedVolumes)
            put("usesFolder", problem.usesFolder)
        }
        is Problem.DockerVolume -> put("containers", strings(problem.containers))
        is Problem.UnnamedVolumes -> put("unnamedVolumes", problem.count)
        is Problem.IgnoredFiles -> put("entries", strings(problem.entries))
        is Problem.CheckFailed -> {
            put("reason", problem.reason.name.lowercase())
            put("detail", problem.detail)
        }
        Problem.ProjectWithoutGit, Problem.FolderRemote,
        Problem.SecretSetting, Problem.SecretKey, Problem.Keystore,
        -> Unit
    }
}

private fun strings(values: List<String>) = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }

/** [2] ASCII 밖의 글자를 이스케이프. Windows 는 출력 인코딩이 환경마다 달라 한글을 그대로 쓰면 깨진다 */
private fun escapeNonAscii(text: String) = buildString {
    text.forEach { if (it > '~') append("\\u%04x".format(it.code)) else append(it) }
}

private val NOT_CHECKED =
    listOf("secrets_outside_projects", "databases_outside_docker", "unrecognized_folders", "bare_repositories")
