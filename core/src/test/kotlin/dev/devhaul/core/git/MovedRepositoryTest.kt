package dev.devhaul.core.git

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MovedRepositoryTest {
    @TempDir
    lateinit var root: Path

    @Test
    fun `커밋과 줄바꿈만 다른 파일을 되돌리고 고친 파일은 그대로 둔다`() {
        val repository = FakeRepository.create(root)
        fun file(name: String) = repository.path.resolve(name)
        val names = listOf("gradlew", "한글 이름.txt", "edited.txt", "run.bat", "windows.txt")
        file(".gitattributes").writeText("*.bat text eol=crlf\n")
        names.forEach { file(it).writeText(if (it == "windows.txt") "a\r\nb\r\n" else "a\nb\n") }
        repository.git("-c", "core.autocrlf=false", "add", ".")
        repository.commit("하나")
        // Windows 의 git 이 풀어 놓은 상태
        names.forEach { file(it).writeText("a\r\nb\r\n") }
        // git 이 CRLF 파일의 크기와 시각을 기록해 둔다. 기록과 같은 파일은 다시 꺼내지 않으려 한다
        repository.git("-c", "core.autocrlf=true", "add", ".")
        file("edited.txt").writeText("a\r\nb\r\n고침\r\n")
        file("new.txt").writeText("a\r\n")

        assertEquals(2, restoreLineEndings(repository.path))
        assertEquals("a\nb\n", file("gradlew").readText())
        assertEquals("a\nb\n", file("한글 이름.txt").readText())
        assertEquals("a\r\nb\r\n고침\r\n", file("edited.txt").readText())
        assertEquals("a\r\n", file("new.txt").readText())
        // 커밋에도 CRLF 이거나 CRLF 로 두기로 정한 파일
        assertEquals("a\r\nb\r\n", file("windows.txt").readText())
        assertEquals("a\r\nb\r\n", file("run.bat").readText())
    }

    @Test
    fun `운영체제에 따라 다른 설정만 바꾼다`() {
        val repository = FakeRepository.create(root)
        val config = repository.path.resolve(".git/config")
        repository.git("config", "user.name", "tester")
        adjustConfig(repository.path, config, windows = true)
        assertContains(config.readText(), Regex("filemode = false"))
        assertContains(config.readText(), Regex("ignorecase = true"))
        adjustConfig(repository.path, config, windows = false)
        assertContains(config.readText(), Regex("filemode = true"))
        assertFalse("ignorecase" in config.readText() || "symlinks" in config.readText())
        assertContains(config.readText(), "tester")
    }
}
