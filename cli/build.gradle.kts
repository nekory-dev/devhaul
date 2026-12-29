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

// --version 이 읽는 값
tasks.jar {
    manifest {
        attributes("Implementation-Version" to project.version)
    }
}
