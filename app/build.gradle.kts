import org.jlleitschuh.gradle.ktlint.KtlintExtension

plugins {
    kotlin("jvm")
    kotlin("plugin.serialization") version "2.5.0"
    id("org.jlleitschuh.gradle.ktlint")
    application
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("net.java.dev.jna:jna:5.19.1")

    testImplementation("org.junit.jupiter:junit-jupiter:5.14.5")
    testImplementation("io.mockk:mockk:1.14.13")
    testImplementation(project(":example-mod"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

application {
    mainClass.set("tgmod.MainKt")
    // Путь к libtdjson.so можно задать переменной окружения TDJSON_DIR,
    // например: TDJSON_DIR=/tmp/opencode/tdlib-build gradle :app:run
    System.getenv("TDJSON_DIR")?.takeIf { it.isNotBlank() }?.let {
        applicationDefaultJvmArgs = listOf("-Djna.library.path=$it")
    }
}

tasks.test {
    useJUnitPlatform()
}

extensions.configure<KtlintExtension> {
    filter {
        exclude { it.file.path.contains("/build/") }
    }
}
