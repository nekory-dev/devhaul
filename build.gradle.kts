import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
}

subprojects {
    group = "dev.devhaul"
    // 릴리즈는 태그의 버전을 넘겨준다
    version = providers.gradleProperty("releaseVersion").getOrElse("0.1.0-SNAPSHOT")

    // 모듈 공통: JDK 버전, 경고 차단, JUnit 실행
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<KotlinJvmProjectExtension> {
            jvmToolchain(25)
            compilerOptions.allWarningsAsErrors = true
        }
    }
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        // 실제 git 을 띄우는 시험이 많아 동시에 돌린다. 시험마다 임시 폴더를 따로 쓴다
        systemProperty("junit.jupiter.execution.parallel.enabled", "true")
        systemProperty("junit.jupiter.execution.parallel.mode.default", "concurrent")
    }
}
