package dev.devhaul.core.check

import dev.devhaul.core.git.FakeRepository
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.relativeTo
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SecretFilesTest {
    @TempDir
    lateinit var root: Path

    private fun FakeRepository.write(vararg names: String) = apply {
        names.forEach { path.resolve(it).createParentDirectories().writeText("FAKE_SECRET_VALUE") }
    }

    private fun FakeRepository.secrets() =
        checkSecrets(path).associate { it.path.relativeTo(path).invariantSeparatorsPathString to it.kind }

    @Test
    fun `이름으로 종류를 구분한다`() {
        val expected = mapOf(
            SecretKind.ENVIRONMENT to listOf(".env", ".env.local", ".ENV", "prod.env", ".envrc"),
            SecretKind.SPRING_SETTING to listOf("application.yml", "application-local.yml", "application-prod.properties"),
            SecretKind.KEY to listOf("server.pem", "AuthKey.p8", "id_ed25519", "my-service-account.json", "credentials.json"),
            SecretKind.KEYSTORE to listOf("release.keystore", "upload.jks", "cert.p12"),
            null to listOf(
                ".env.example", ".env.sample", "application-example.yml", "id_ed25519.pub", "debug.keystore",
                "._release.keystore", "environment.ts", "applications.yml", "package.json", "env",
            ),
        )
        expected.forEach { (kind, names) -> names.forEach { assertEquals(kind, secretKind(it), it) } }
    }

    @Test
    fun `무시하는 파일과 무시하는 폴더 안의 파일을 찾는다`() {
        val repository = FakeRepository.create(root).write(".env", "비밀/release.keystore", "server.pem")
        repository.path.resolve(".gitignore").writeText(".env\n비밀/\n")
        assertEquals(
            mapOf(
                ".env" to FindingKind.SECRET_SETTING,
                "server.pem" to FindingKind.SECRET_KEY,
                "비밀/release.keystore" to FindingKind.KEYSTORE,
            ),
            repository.secrets(),
        )
    }

    @Test
    fun `Git 에 있는 파일은 알리지 않는다`() {
        val repository = FakeRepository.create(root).write("src/application.yml")
        repository.git("add", ".")
        assertEquals(emptyMap(), repository.secrets())
    }

    @Test
    fun `다시 만들 수 있는 폴더는 건너뛴다`() {
        val repository = FakeRepository.create(root)
            .write("node_modules/a/test.pem", "app/build/resources/application-local.yml", "app/builder/.env")
        assertEquals(setOf("app/builder/.env"), repository.secrets().keys)
    }

    @Test
    fun `안쪽 저장소의 파일은 한 번만 알린다`() {
        FakeRepository.create(root, "outer").commit("하나")
        FakeRepository.create(root, "outer/inner").commit("하나").write(".env")
        assertEquals(1, checkUp(root.resolve("outer")).findings.count { it.kind == FindingKind.SECRET_SETTING })
    }

    @Test
    fun `값을 결과에 넣지 않는다`() {
        val repository = FakeRepository.create(root).write(".env", "a.pem", "b.jks")
        assertFalse("FAKE_SECRET_VALUE" in checkUp(repository.path).toString())
    }
}
