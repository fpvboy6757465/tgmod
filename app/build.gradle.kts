import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jlleitschuh.gradle.ktlint.KtlintExtension

plugins {
    kotlin("jvm")
    kotlin("plugin.serialization") version "2.5.0"
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("org.jlleitschuh.gradle.ktlint")
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("net.java.dev.jna:jna:5.19.1")
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)

    testImplementation("org.junit.jupiter:junit-jupiter:5.14.5")
    testImplementation("io.mockk:mockk:1.14.13")
    testImplementation(project(":example-mod"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    sourceSets["main"].kotlin.srcDir("../shared/src/main/kotlin")

    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks.test {
    useJUnitPlatform()
}

extensions.configure<KtlintExtension> {
    filter {
        exclude { it.file.path.contains("/build/") }
    }
}

// compose.desktop.currentOs и material3 тянут общий runtime-desktop: в дистрибутив кладём один экземпляр.
tasks.withType<Sync>().configureEach {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

val appResourcesDir = layout.buildDirectory.dir("app-resources")
val nativeDir = rootProject.layout.projectDirectory.dir("native")

// libtdjson не коммитится (48 МБ): Linux-сборка берёт native/libtdjson.so,
// Windows-сборка в CI кладёт DLL в native/windows/.
val prepareNativeResources =
    tasks.register<Sync>("prepareNativeResources") {
        into(appResourcesDir)
        from(nativeDir) {
            include("libtdjson.so")
            into("linux")
        }
        from(nativeDir.dir("windows")) {
            include("*.dll")
            into("windows")
        }
    }

tasks.matching { it.name.endsWith("AppResources") }.configureEach {
    dependsOn(prepareNativeResources)
}

compose.desktop {
    application {
        mainClass = "tgmod.gui.GuiMainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Exe)
            packageName = "tgmod"
            packageVersion = "0.1.0"
            description = "Telegram client on TDLib with pluggable mods"
            vendor = "fpvboy6757465"
            appResourcesRootDir.set(appResourcesDir)

            linux {
                packageName = "tgmod"
                debMaintainer = "fpvboy6757465@users.noreply.github.com"
                appCategory = "Network"
                menuGroup = "Network"
                shortcut = true
                iconFile.set(rootProject.file("packaging/icon.png"))
            }

            windows {
                menuGroup = "tgmod"
                shortcut = true
                perUserInstall = true
                upgradeUuid = "7f4f1c7e-9c6c-4c6e-9d0e-0d2d8a2e0b11"
                exePackageVersion = "0.1.0"
                iconFile.set(rootProject.file("packaging/icon.ico"))
            }
        }
    }
}
