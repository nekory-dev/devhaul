plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

dependencies {
    implementation(project(":core"))
    implementation(libs.clikt)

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

tasks.test {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

// --version 이 읽는 값
tasks.jar {
    manifest {
        attributes("Implementation-Version" to project.version)
    }
}
