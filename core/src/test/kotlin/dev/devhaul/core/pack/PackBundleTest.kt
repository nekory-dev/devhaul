package dev.devhaul.core.pack

import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.git.FakeRepository
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.text.Normalizer
import kotlin.io.path.createDirectories
import kotlin.io.path.createDirectory
import kotlin.io.path.createParentDirectories
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.moveTo
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 비밀번호 계산을 가볍게 해 여러 시험을 동시에 돌린다 */
private const val LIGHT = 4

class PackBundleTest {
    @TempDir
    lateinit var temp: Path

    private val root by lazy { temp.toRealPath().resolve("projects").createDirectory() }
    private val usb by lazy { temp.toRealPath().resolve("usb").createDirectory() }
    private val password = "fake test password"

    private fun write(path: String, content: String = path) =
        root.resolve(path).createParentDirectories().apply { writeText(content) }

    private fun repository(name: String = "shop-api") = FakeRepository.create(root.parent, "projects/$name")

    private fun names(paths: List<Path>) = paths.map { it.relativeTo(root).invariantSeparatorsPathString }

    private fun notes(plan: PackPlan, kind: NoteKind) = names(plan.notes.filter { it.kind == kind }.map { it.path })

    private fun pack(plan: PackPlan = planPack(root), secrets: Set<Path> = emptySet()) =
        packBundle(plan, secrets, usb.resolve("a.haul"), password, LIGHT)

    @Test
    fun `저장소의 커밋과 커밋하지 않은 파일을 모두 묶는다`() {
        val repository = repository()
        write("shop-api/.gitignore", "build/\nnotes/\n")
        write("shop-api/메모 1.txt")
        write("shop-api/notes/memo.md")
        write("shop-api/build/app.jar")
        repository.commit("하나")

        val plan = planPack(root)
        pack(plan)
        val manifest = verifyBundle(usb.resolve("a.haul"), password)
        val files = manifest.files.map { it.path }
        assertContains(files, "shop-api/메모 1.txt")
        assertContains(files, "shop-api/notes/memo.md")
        assertContains(files, "shop-api/.git/HEAD")
        // 빈 폴더가 빠지면 새 컴퓨터에서 저장소로 알아보지 못할 수 있다
        assertContains(manifest.emptyFolders, "shop-api/.git/refs/tags")
        assertEquals(listOf("shop-api/build"), notes(plan, NoteKind.REGENERATED))
        assertFalse(files.any { it.startsWith("shop-api/build") })
        assertEquals(listOf("a.haul"), usb.listDirectoryEntries().map { it.name })
    }

    @Test
    fun `build 라는 이름이어도 직접 쓴 코드는 빼지 않는다`() {
        repository()
        write("shop-api/src/build/Tool.kt")
        write("tool/package.json")
        write("tool/src/target/Main.kt")
        write("tool/build/out.js")
        write("tool/node_modules/a/index.js")
        val plan = planPack(root)
        val files = names(plan.files.map { it.path })
        assertContains(files, "shop-api/src/build/Tool.kt")
        assertContains(files, "tool/src/target/Main.kt")
        assertEquals(listOf("tool/build", "tool/node_modules"), notes(plan, NoteKind.REGENERATED))
    }

    @Test
    fun `비밀 파일은 고른 것만 묶는다`() {
        val repository = repository()
        write("shop-api/.gitignore", ".env\n")
        write("shop-api/test-key.pem")
        repository.git("add", ".")
        repository.commit("하나")
        val env = write("shop-api/.env", "PASSWORD=fake")
        val key = write("shop-api/release.jks")

        val plan = planPack(root)
        assertEquals(mapOf(env to true, key to false), plan.secrets.associate { it.path to it.bulk })
        // 이미 커밋에 들어 있는 파일은 묻지 않는다
        assertContains(plan.files.map { it.path }, root.resolve("shop-api/test-key.pem"))

        pack(plan, setOf(env))
        val manifest = verifyBundle(usb.resolve("a.haul"), password)
        assertContains(manifest.files.map { it.path }, "shop-api/.env")
        assertFalse(manifest.files.any { it.path == "shop-api/release.jks" })
        assertContains(manifest.notes, NoteEntry("shop-api/release.jks", "secret"))
    }

    @Test
    fun `안쪽 저장소는 바깥에서 무시해도 자기 규칙으로 묶는다`() {
        repository()
        write("shop-api/.gitignore", "out/\n")
        FakeRepository.create(root.parent, "projects/shop-api/out/inner").commit("하나")
        write("shop-api/out/inner/a.txt")
        write("shop-api/out/inner/.env")
        val plan = planPack(root)
        assertEquals(listOf("shop-api"), names(plan.projects))
        assertContains(names(plan.files.map { it.path }), "shop-api/out/inner/a.txt")
        assertEquals(listOf("shop-api/out/inner/.env"), names(plan.secrets.map { it.path }))
    }

    @Test
    fun `프로젝트에 없는 것과 읽을 수 없는 저장소를 알린다`() {
        repository("team/shop-api")
        write("team/notes.txt")
        write("photos/a/b.jpg")
        write("broken/.git", "gitdir: 없는 폴더")
        val plan = planPack(root)
        assertEquals(listOf("photos", "team/notes.txt"), names(plan.outside))
        assertEquals(listOf("broken"), notes(plan, NoteKind.GIT_FAILED))
    }

    @Test
    fun `프로젝트가 아닌 것 중 숨긴 것과 링크와 다시 만들 수 있는 것은 고를 수 없다`() {
        write("shop/package.json", "{}")
        write("notes.txt")
        write(".hidden/config")
        write("._notes.txt")
        write("node_modules/a/index.js")
        write("server.pem", "fake")
        val plan = planPack(root)
        assertEquals(listOf("notes.txt", "server.pem"), names(plan.takeable))
        val all = plan.withExtras()
        assertEquals(listOf("server.pem"), names(all.secrets.map { it.path }))
        assertEquals(plan, all.only(plan.projects.toSet()).copy(extras = emptySet()))
    }

    @Test
    fun `연결된 작업 폴더는 Git 이 이어지지 않는다고 알린다`() {
        repository().commit("하나").git("worktree", "add", "--quiet", "../shop-api-fix")
        val plan = planPack(root)
        assertEquals(listOf("shop-api-fix"), notes(plan, NoteKind.GIT_ELSEWHERE))
        assertContains(names(plan.files.map { it.path }), "shop-api-fix/.git")
    }

    @Test
    fun `저장소를 직접 지정해도 폴더 이름을 지킨다`() {
        repository()
        write("shop-api/a.txt")
        pack(planPack(root.resolve("shop-api")))
        assertContains(verifyBundle(usb.resolve("a.haul"), password).files.map { it.path }, "shop-api/a.txt")
    }

    // Windows 에서는 관리자 권한이 있어야 링크를 만들 수 있다
    @Test
    fun `macOS 의 풀린 한글 이름을 Git 에 적힌 이름으로 묶는다`() {
        val name = "한글.txt"
        val apart = Normalizer.normalize(name, Normalizer.Form.NFD)
        val repository = repository("app")
        repository.path.resolve(name).writeText("a")
        repository.git("add", ".")
        // macOS 의 디스크처럼 이름을 자모로 푼다. 다른 이름을 거쳐야 macOS 에서도 바뀐다
        repository.path.resolve(name).moveTo(repository.path.resolve("t")).moveTo(repository.path.resolve(apart))
        repository.path.resolve(Normalizer.normalize("새 폴더", Normalizer.Form.NFD)).createDirectories()

        val plan = planPack(root, OperatingSystem.MACOS)
        val file = plan.files.single { it.path.extension == "txt" }
        assertEquals(false, file.executable)
        pack(plan)
        val manifest = verifyBundle(usb.resolve("a.haul"), password)
        assertTrue("app/$name" in manifest.files.map { it.path })
        assertTrue("app/새 폴더" in manifest.emptyFolders)
        // 다른 운영체제에서는 두 이름이 서로 다른 파일이다
        if (OperatingSystem.detect() != OperatingSystem.MACOS) {
            assertEquals(null, planPack(root, OperatingSystem.LINUX).files.single { it.path.extension == "txt" }.executable)
        }
    }

    @DisabledOnOs(OS.WINDOWS)
    @Test
    fun `링크는 따라가지 않고 가리키는 곳만 적는다`() {
        repository()
        write("outside/big.bin")
        root.resolve("shop-api/link").createSymbolicLinkPointingTo(Path.of("../outside"))
        val script = write("shop-api/run.sh")
        Files.setPosixFilePermissions(script, java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"))
        pack()
        val manifest = verifyBundle(usb.resolve("a.haul"), password)
        assertEquals(listOf(LinkEntry("shop-api/link", "../outside")), manifest.links)
        assertEquals(true, manifest.files.single { it.path == "shop-api/run.sh" }.executable)
        assertFalse(manifest.files.any { "big.bin" in it.path })
    }

    @Test
    fun `손상되거나 잘린 묶음과 틀린 비밀번호를 거부한다`() {
        write("tool/package.json")
        write("tool/big.bin").writeBytes(ByteArray(300_000) { (it * 31 % 251).toByte() })
        pack()
        val good = usb.resolve("a.haul").readBytes()
        val bad = usb.resolve("bad.haul")
        assertFailsWith<WrongPasswordException> { verifyBundle(usb.resolve("a.haul"), "wrong password") }
        val damaged = mapOf(
            "마지막 바이트" to good.copyOf().also { it[good.size - 1] = (it[good.size - 1] + 1).toByte() },
            "가운데" to good.copyOf().also { it[good.size / 2] = (it[good.size / 2] + 1).toByte() },
            "잘림" to good.copyOf(good.size - 100),
            "덧붙음" to good + 0,
            "빈 파일" to ByteArray(0),
        )
        damaged.forEach { (name, bytes) ->
            bad.writeBytes(bytes)
            assertFailsWith<DamagedBundleException>(name) { verifyBundle(bad, password) }
        }
    }

    @Test
    fun `묶기 전에 사라진 파일이 있으면 멈추고 아무것도 남기지 않는다`() {
        write("tool/package.json")
        val file = write("tool/a.txt")
        val plan = planPack(root)
        file.deleteExisting()
        assertEquals(file, assertFailsWith<SourceChangedException> { pack(plan) }.path)
        assertTrue(usb.listDirectoryEntries().isEmpty())
    }

    // 파일 잠금이 읽기를 막는 것은 Windows 뿐이다
    @EnabledOnOs(OS.WINDOWS)
    @Test
    fun `잠긴 파일은 건너뛰고 알린다`() {
        write("tool/package.json")
        val locked = write("tool/local.mv.db")
        FileChannel.open(locked, StandardOpenOption.WRITE).use { channel ->
            channel.lock().use { assertEquals(listOf(locked), pack().unreadable) }
        }
        val manifest = verifyBundle(usb.resolve("a.haul"), password)
        assertEquals(listOf("tool/package.json"), manifest.files.map { it.path })
        assertContains(manifest.notes, NoteEntry("tool/local.mv.db", "unreadable"))
    }

    @Test
    fun `이미 있는 묶음을 덮어쓰지 않고 묶을 프로젝트 안에 만들지 않는다`() {
        write("tool/package.json")
        val existing = usb.resolve("a.haul").apply { writeText("먼저 있던 묶음") }
        assertFailsWith<java.nio.file.FileAlreadyExistsException> { pack() }
        assertContentEquals("먼저 있던 묶음".toByteArray(), existing.readBytes())
        val inside = root.resolve("tool/b.haul")
        assertFailsWith<DestinationInsideException> { packBundle(planPack(root), emptySet(), inside, password, LIGHT) }
        assertFalse(inside.exists())
        assertEquals(listOf("a.haul"), usb.listDirectoryEntries().map { it.name })
    }
}
