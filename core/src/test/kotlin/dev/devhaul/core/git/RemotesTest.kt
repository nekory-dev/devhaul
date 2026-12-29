package dev.devhaul.core.git

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class RemotesTest {
    @TempDir
    lateinit var root: Path

    @Test
    fun `주소가 폴더인지 네트워크인지 구분한다`() {
        val folders = listOf("/srv/a.git", "../a.git", "C:\\repos\\a.git", "C:/repos/a.git", "file:///srv/a.git", "./a:b")
        val networks = listOf("https://example.com/a.git", "git@example.com:a/b.git", "ssh://example.com/a", "\\\\nas\\a", "//nas/a")
        assertEquals(folders, (folders + networks).filter(::isFolder))
    }

    @Test
    fun `원격의 위치를 구분한다`() {
        val repository = FakeRepository.create(root)
        assertEquals(RemoteLocation.NONE, findRemoteLocation(repository.path))
        repository.git("config", "remote.origin.prune", "true")
        assertEquals(RemoteLocation.NONE, findRemoteLocation(repository.path), "주소가 없는 설정은 원격이 아니다")
        repository.addRemote("backup")
        assertEquals(RemoteLocation.FOLDER_ONLY, findRemoteLocation(repository.path))
        repository.git("remote", "add", "github", "https://example.com/a.git")
        assertEquals(RemoteLocation.NETWORK, findRemoteLocation(repository.path))
    }
}
