package dev.devhaul.core.git

import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.io.path.setLastModifiedTime

private const val FILES_PER_COMMAND = 100

/**
 * [1] 다른 운영체제에서 온 저장소의 Git 설정 맞추기
 * - git 이 저장소를 만들 때 운영체제에 맞춰 적는 값. 그대로 두면 바꾸지 않은 파일이 바뀐 것으로 보이거나 대소문자를 구분하지 못함
 * - [config]: `.git/config` 파일
 */
internal fun adjustConfig(repository: Path, config: Path, windows: Boolean) {
    val git = GitCommand(repository)
    fun set(name: String, value: String) = git.lines("config", "--file", config.toString(), name, value)
    // 5: 지울 값이 없음
    fun unset(name: String) = git.lines("config", "--file", config.toString(), "--unset-all", name, emptyExitCode = 5)
    set("core.filemode", (!windows).toString())
    if (windows) {
        set("core.ignorecase", "true")
        set("core.symlinks", "false")
    } else {
        unset("core.ignorecase")
        // 저장소에 링크가 있으면 Windows 에서 일반 파일로 풀려 있으므로 그대로 둔다
        if (git.records("ls-files", "--stage", "-z").none { it.startsWith("120000") }) unset("core.symlinks")
    }
}

/**
 * [2] Windows 가 CRLF 로 바꿔 둔 줄바꿈을 커밋된 LF 로 되돌리기
 * - 그대로 두면 Linux 에서 모든 파일이 바뀐 것으로 보이고 셸 스크립트가 실행되지 않음
 * - 줄바꿈 말고는 커밋과 같은 파일만 바꿈. 사용자가 고친 파일과 CRLF 로 두기로 정한 파일은 건드리지 않음
 * - 바꾼 파일 수를 반환
 */
internal fun restoreLineEndings(repository: Path): Int {
    val git = GitCommand(repository)
    // status 는 크기만 달라도 바뀐 것으로 보므로 내용을 비교하는 diff 를 쓴다
    val modified = git.records("-c", "core.autocrlf=input", "diff", "--name-only", "--no-ext-diff", "--no-renames", "-z").toSet()
    // 형식: i/lf w/crlf attr/text=auto<탭>이름
    val converted = git.records("ls-files", "--eol", "-z").mapNotNull { record ->
        val (state, name) = record.split('\t', limit = 2)
        val fields = state.split(' ').filter { it.isNotEmpty() }
        name.takeIf { "i/lf" in fields && "w/crlf" in fields && "eol=crlf" !in fields && it !in modified }
    }
    // git 은 기록해 둔 시각과 크기가 같은 파일을 다시 꺼내지 않으므로 시각을 바꿔 둔다
    converted.forEach { repository.resolve(it).setLastModifiedTime(FileTime.fromMillis(0)) }
    converted.chunked(FILES_PER_COMMAND).forEach {
        git.lines("-c", "core.autocrlf=false", "checkout-index", "--force", "--index", "--", *it.toTypedArray())
    }
    return converted.size
}
