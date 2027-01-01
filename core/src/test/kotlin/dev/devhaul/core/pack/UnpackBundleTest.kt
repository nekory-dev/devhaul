package dev.devhaul.core.pack

import dev.devhaul.core.OperatingSystem
import dev.devhaul.core.git.FakeRepository
import kage.Age
import kage.crypto.scrypt.ScryptRecipient
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.createDirectory
import kotlin.io.path.createParentDirectories
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.outputStream
import kotlin.io.path.readBytes
import kotlin.io.path.readSymbolicLink
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val LIGHT = 4

class UnpackBundleTest {
    @TempDir
    lateinit var temp: Path

    private val root by lazy { temp.toRealPath().resolve("old").createDirectory() }
    private val target by lazy { temp.toRealPath().resolve("new") }
    private val bundle by lazy { temp.toRealPath().resolve("a.haul") }
    private val password = "fake test password"

    private fun write(path: String, content: String = path) =
        root.resolve(path).createParentDirectories().apply { writeText(content) }

    private fun pack() = packBundle(planPack(root), emptySet(), bundle, password, LIGHT)

    private fun plan(system: OperatingSystem? = OperatingSystem.detect()) = planRestore(openBundle(bundle, password), target, system)

    /** pack 이 만들지 않는 묶음. 이 운영체제에서 만들 수 없는 이름도 넣을 수 있다 */
    private fun forge(paths: List<String>, os: String = "linux", links: List<LinkEntry> = emptyList(), version: Int = 1) {
        val hash = MessageDigest.getInstance("SHA-256").digest("x".toByteArray()).toHex()
        val manifest = Manifest(version, os, listOf("p"), paths.map { FileEntry(it, 1, hash, 0, null) }, emptyList(), links, emptyList())
        val encrypted = Age.encryptStream(listOf(ScryptRecipient(password.toByteArray(), LIGHT)), bundle.outputStream())
        ZipOutputStream(encrypted).use { zip ->
            paths.forEach {
                zip.putNextEntry(ZipEntry(FILES + it))
                zip.write("x".toByteArray())
            }
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(encode(manifest))
        }
    }

    private fun snapshot(folder: Path) = Files.walk(folder).use { paths ->
        paths.toList().associate { folder.relativize(it).toString() to if (it.isDirectory()) null else it.readBytes().toHex() }
    }

    @Test
    fun `묶은 것과 똑같이 복원한다`() {
        val repository = FakeRepository.create(root.parent, "old/team/shop-api")
        write("team/shop-api/src/한글 이름.txt")
        repository.git("add", ".")
        repository.commit("하나")
        write("team/shop-api/uncommitted.txt")
        val old = write("tool/package.json")
        pack()
        val plan = plan()
        assertFalse(target.exists())
        val result = restore(plan)
        assertEquals(snapshot(root), snapshot(target))
        assertEquals(old.getLastModifiedTime().toMillis(), target.resolve("tool/package.json").getLastModifiedTime().toMillis())
        assertTrue(result.problems.isEmpty())
    }

    @Test
    fun `프로젝트가 아닌 낱개 파일과 폴더도 고른 것만 복원한다`() {
        write("shop/package.json", "{}")
        write("team/app/package.json", "{}")
        write("team/notes.md")
        write("team/left.md")
        write("photos/2026/a.jpg")
        write("photos/id_rsa", "fake")
        root.resolve("empty").createDirectory()
        val all = planPack(root).withExtras()
        val chosen = all.only(setOf("shop", "team/notes.md", "photos", "empty").map(root::resolve).toSet())
        assertEquals(listOf(root.resolve("team/left.md")), chosen.outside)
        packBundle(chosen, emptySet(), bundle, password, LIGHT)

        val contents = openBundle(bundle, password)
        assertEquals(listOf("empty", "photos", "team/notes.md"), contents.projects.filter { it.extra }.map { it.name }.sorted())
        // 낱개 파일을 복원하지 못하는 예전 버전은 열지 않고 업데이트하라고 한다
        assertEquals(2, contents.manifest.formatVersion)
        // 폴더 안의 비밀 파일은 따로 골라야 한다
        assertEquals(listOf("photos/id_rsa" to NoteKind.SECRET), contents.notes)
        restore(plan())
        assertEquals("team/notes.md", target.resolve("team/notes.md").readText())
        assertEquals("photos/2026/a.jpg", target.resolve("photos/2026/a.jpg").readText())
        assertTrue(target.resolve("empty").isDirectory())
        assertFalse(target.resolve("team/left.md").exists() || target.resolve("photos/id_rsa").exists())
        // 이미 있는 파일은 덮어쓰지 않는다
        target.resolve("team/notes.md").writeText("new")
        assertTrue(plan().projects.isEmpty())
        assertEquals("new", target.resolve("team/notes.md").readText())
    }

    @Test
    fun `폴더만 고른 묶음은 예전 버전도 열 수 있다`() {
        write("shop/package.json", "{}")
        write("photos/a.jpg")
        packBundle(planPack(root).withExtras(), emptySet(), bundle, password, LIGHT)
        assertEquals(1, openBundle(bundle, password).manifest.formatVersion)
    }

    @Test
    fun `이미 있는 프로젝트와 중단된 복원은 건드리지 않고 나머지만 복원한다`() {
        listOf("a", "b", "c").forEach { write("$it/package.json") }
        pack()
        val mine = target.resolve("a/mine.txt").createParentDirectories().apply { writeText("내 파일") }
        target.resolve("b.devhaul-part").createDirectories()
        val plan = plan()
        assertEquals(
            listOf(RestoreProblem("a", RestoreProblemKind.EXISTS), RestoreProblem("b", RestoreProblemKind.LEFTOVER)),
            plan.problems,
        )
        restore(plan)
        assertEquals("내 파일", mine.readText())
        assertEquals(listOf("a", "b.devhaul-part", "c"), target.listDirectoryEntries().map { it.name }.sorted())
        assertFalse(target.resolve("a/package.json").exists())
    }

    @Test
    fun `미리보기 뒤에 묶음이 손상되면 아무것도 남기지 않는다`() {
        write("a/package.json")
        write("a/big.txt", "내용".repeat(100_000))
        pack()
        val plan = plan()
        val bytes = bundle.readBytes()
        bundle.writeBytes(bytes.also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        assertFailsWith<DamagedBundleException> { restore(plan) }
        assertTrue(target.listDirectoryEntries().isEmpty())
    }

    @Test
    fun `쓰는 도중에 실패하면 만들던 것을 지운다`() {
        write("a/package.json")
        write("b/package.json")
        pack()
        val plan = plan()
        // 미리보기 뒤에 생긴 폴더는 덮어쓰지 않는다
        val mine = target.resolve("b.devhaul-part/mine.txt").createParentDirectories().apply { writeText("내 파일") }
        assertFailsWith<RestoreFailedException> { restore(plan) }
        assertEquals(listOf("b.devhaul-part"), target.listDirectoryEntries().map { it.name })
        assertEquals("내 파일", mine.readText())
    }

    @Test
    fun `대상 폴더 밖에 쓰는 묶음과 새 형식의 묶음을 거부한다`() {
        listOf("p/../../evil", "../evil", "/evil", "p//evil", "other/evil").forEach {
            forge(listOf(it))
            assertFailsWith<DamagedBundleException>(it) { openBundle(bundle, password) }
        }
        forge(listOf("p/a"), version = 3)
        assertFailsWith<NewerBundleException> { openBundle(bundle, password) }
    }

    @Test
    fun `Windows 에서 만들 수 없는 이름을 미리 알리고 나머지를 복원한다`() {
        forge(listOf("p/ok.txt", "p/a:b", "p/con.txt", "p/end.", "p/Read.me", "p/read.me", "p/Dir", "p/dir/x"))
        val plan = plan(OperatingSystem.WINDOWS)
        assertEquals(
            mapOf(
                RestoreProblemKind.NAME to listOf("p/a:b", "p/con.txt", "p/end."),
                RestoreProblemKind.CASE to listOf("p/read.me", "p/Dir"),
            ),
            plan.problems.groupBy({ it.kind }, { it.path }),
        )
        restore(plan)
        assertEquals(listOf("Read.me", "dir", "ok.txt"), target.resolve("p").listDirectoryEntries().map { it.name }.sorted())
        assertTrue(plan(OperatingSystem.LINUX).problems.single().kind == RestoreProblemKind.EXISTS)
    }

    @Test
    fun `macOS 에서는 글자를 합치면 같은 이름을 하나만 복원한다`() {
        val apart = java.text.Normalizer.normalize("p/한글", java.text.Normalizer.Form.NFD)
        forge(listOf("p/한글", apart))
        assertEquals(listOf(RestoreProblem(apart, RestoreProblemKind.CASE)), plan(OperatingSystem.MACOS).problems)
        assertTrue(plan(OperatingSystem.LINUX).problems.isEmpty())
    }

    @DisabledOnOs(OS.WINDOWS)
    @Test
    fun `링크와 실행 권한을 복원하고 밖을 가리키는 링크는 만들지 않는다`() {
        write("p/package.json")
        write("p/run", "#!/bin/sh\n").toFile().setExecutable(true)
        write("p/plain", "#!/bin/sh\n")
        root.resolve("p/inside").createSymbolicLinkPointingTo(Path.of("run"))
        root.resolve("p/outside").createSymbolicLinkPointingTo(Path.of("../../secret"))
        root.resolve("p/absolute").createSymbolicLinkPointingTo(Path.of("/etc"))
        pack()
        val result = restore(plan())
        assertEquals(Path.of("run"), target.resolve("p/inside").readSymbolicLink())
        assertEquals(listOf("p/absolute", "p/outside"), result.problems.map { it.path }.sorted())
        assertEquals(listOf(true, false), listOf("run", "plain").map { Files.isExecutable(target.resolve("p/$it")) })

        // Windows 는 실행 권한을 적지 못하므로 스크립트인지 보고 준다
        target.toFile().deleteRecursively()
        forge(listOf("p/a"), os = "windows", links = listOf(LinkEntry("p/link", "sub\\a")))
        restore(plan())
        assertEquals(Path.of("sub/a"), target.resolve("p/link").readSymbolicLink())
        assertFalse(Files.isExecutable(target.resolve("p/a")))
    }

    @Test
    fun `프로젝트 목록이 없는 초기 묶음도 연다`() {
        assertContentEquals(listOf("a", "b"), Manifest(1, null, files = listOf("a/x", "a/y", "b/x").map { FileEntry(it, 0, "", 0, null) },
            emptyFolders = emptyList(), links = emptyList(), notes = emptyList()).let { BundleContents(bundle, password, it).projects.map { p -> p.name } })
    }
}
