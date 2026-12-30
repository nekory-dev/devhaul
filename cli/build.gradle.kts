import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

dependencies {
    implementation(project(":core"))
    implementation(libs.clikt)
    implementation(libs.serialization.json)

    testImplementation(testFixtures(project(":core")))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.kotlin.test)
    testRuntimeOnly(libs.junit.launcher)
}

application {
    applicationName = "devhaul"
    mainClass = "dev.devhaul.cli.MainKt"
    // 터미널 라이브러리(JNA)의 네이티브 호출 허용. 없으면 실행할 때마다 JVM 경고가 나온다
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

// Gradle 은 앱의 출력을 UTF-8 로 읽는다. 한국어 Windows 의 기본값(MS949)이면 한글이 깨진다
tasks.named<JavaExec>("run") {
    jvmArgs(application.applicationDefaultJvmArgs + listOf("-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8"))
}

tasks.test {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

// update 명령이 실행하는 설치 스크립트
tasks.processResources {
    from(rootProject.files("install.ps1", "install.sh"))
}

// --version 이 읽는 값
tasks.jar {
    manifest {
        attributes("Implementation-Version" to project.version)
    }
}

// 함께 배포하는 라이브러리의 라이선스를 빠뜨리지 않게 한다
val checkNotices = tasks.register("checkNotices") {
    description = "THIRD-PARTY.md 에 없는 라이브러리가 있으면 실패한다"
    val notices = rootProject.file("THIRD-PARTY.md")
    val libraries = configurations.runtimeClasspath.get().incoming.artifacts.resolvedArtifacts.map { artifacts ->
        artifacts.mapNotNull { (it.id.componentIdentifier as? ModuleComponentIdentifier)?.moduleIdentifier?.toString() }.sorted()
    }
    inputs.file(notices)
    inputs.property("libraries", libraries)
    doLast {
        val listed = notices.readLines().filter { it.startsWith("| ") }.map { it.split("|")[1].trim() }
        val missing = libraries.get() - listed.toSet()
        if (missing.isNotEmpty()) throw GradleException("THIRD-PARTY.md 에 없는 라이브러리: $missing")
    }
}
tasks.check { dependsOn(checkNotices) }

// Java 를 설치하지 않은 컴퓨터에서 실행하는 배포본. jpackage 는 실행 중인 운영체제용만 만들 수 있다
val windows = System.getProperty("os.name").startsWith("Windows")
val macos = System.getProperty("os.name").startsWith("Mac")
val appVersion = project.version.toString().removeSuffix("-SNAPSHOT")

val appImage = tasks.register<Exec>("appImage") {
    description = "Java 실행 환경을 함께 묶은 실행 파일을 만든다"
    val launcher = javaToolchains.launcherFor(java.toolchain).get()
    val input = tasks.installDist.map { it.destinationDir.resolve("lib") }
    val output = layout.buildDirectory.dir("app-image")
    inputs.dir(input)
    outputs.dir(output)

    // jpackage 는 이미 있는 폴더에 쓰지 않는다
    val clean = objects.newInstance<CleanFolder>()
    doFirst { clean.files.delete { delete(output) } }

    // macOS 의 jpackage 는 0 으로 시작하는 버전을 받지 않는다. --version 이 보여 주는 값과는 관계없다
    executable = launcher.metadata.installationPath.file("bin/jpackage" + if (windows) ".exe" else "").asFile.path
    args("--type", "app-image", "--name", "devhaul", "--app-version", if (macos) "1.0.0" else appVersion)
    args("--input", input.get().path, "--dest", output.get().asFile.path)
    args("--main-jar", tasks.jar.get().archiveFileName.get(), "--main-class", application.mainClass.get())
    // jdeps 로 찾은 모듈. java.desktop 은 JNA 의 쓰지 않는 기능만 참조해서 뺐다. jdk.charsets 는 여러 언어의 터미널 인코딩
    args("--add-modules", "java.base,java.logging,java.management,jdk.charsets,jdk.unsupported")
    application.applicationDefaultJvmArgs.forEach { args("--java-options", it) }
    if (windows) args("--win-console")
}

interface CleanFolder {
    @get:Inject
    val files: FileSystemOperations
}

/** [1] 나눠 줄 압축 파일. Linux 는 실행 권한을 지키려고 tar 를 쓴다 */
fun AbstractArchiveTask.packageApp(os: String) {
    from(appImage)
    from(rootProject.files("LICENSE", "THIRD-PARTY.md")) { into("devhaul") }
    useFileSystemPermissions()
    // Gradle 의 기본값은 모든 파일의 날짜를 1980-02-01 로 적는다
    isPreserveFileTimestamps = true
    destinationDirectory = layout.buildDirectory.dir("package")
    archiveFileName = packageName(os, archiveExtension.get())
}

fun packageName(os: String, extension: String): String {
    val arch = if (System.getProperty("os.arch") == "aarch64") "arm64" else "x64"
    return "devhaul-$appVersion-$os-$arch.$extension"
}

val linux = System.getProperty("os.name").startsWith("Linux")
if (windows) {
    tasks.register<Zip>("packageApp") { packageApp("windows") }
} else if (macos) {
    // Gradle 은 앱 안의 링크를 파일로 바꿔 서명을 깨뜨리므로 시스템의 tar 를 쓴다
    tasks.register<Exec>("packageApp") {
        val folder = layout.buildDirectory.dir("package").get().asFile
        val archive = folder.resolve(packageName("macos", "tar.gz"))
        inputs.files(appImage, rootProject.files("LICENSE", "THIRD-PARTY.md"))
        outputs.file(archive)
        doFirst { folder.mkdirs() }
        // ._ 로 시작하는 macOS 전용 파일을 넣지 않는다
        environment("COPYFILE_DISABLE", "1")
        commandLine("tar", "-czf", archive.path, "-s", "/^LICENSE$/devhaul-LICENSE/", "-s", "/^THIRD-PARTY/devhaul-THIRD-PARTY/")
        args("-C", layout.buildDirectory.dir("app-image").get().asFile.path, "devhaul.app", "-C", rootDir.path, "LICENSE", "THIRD-PARTY.md")
    }
} else if (linux) {
    tasks.register<Tar>("packageApp") {
        compression = Compression.GZIP
        archiveExtension = "tar.gz"
        packageApp("linux")
    }
}
