import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// Android is opt-in via an EXPLICIT signal (see :core for the full rationale) — never by sniffing
// ANDROID_HOME, since hosted CI runners ship the SDK preset and would otherwise drag a full Android +
// Compose toolchain into the JVM-only build. The Android APK workflow sets ENABLE_ANDROID=1; local dev
// is detected via local.properties' sdk.dir. Everywhere else `:ui` stays a JVM-only Compose module
// (the desktop window + headless render tests still build). All composables live in commonMain, so the
// `androidTarget()` is purely a build-config addition that lets the Android app host the same UI.
val androidEnabled = System.getenv("ENABLE_ANDROID") == "1" ||
    rootProject.file("local.properties").let { it.exists() && it.readText().contains("sdk.dir") }

if (androidEnabled) {
    pluginManager.apply("com.android.library")
}

kotlin {
    jvm()

    if (androidEnabled) {
        androidTarget {
            compilations.all {
                compileTaskProvider.configure {
                    compilerOptions {
                        jvmTarget.set(JvmTarget.JVM_17)
                    }
                }
            }
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(project(":core"))
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                // :core declares this as `implementation`, so it isn't visible transitively; EditorState
                // needs `delay()` for the chrome priority latch's playback-duration timeout.
                implementation(libs.kotlinx.coroutines.core)
            }
        }
        if (androidEnabled) {
            val androidMain by getting {
                dependencies { implementation(libs.androidx.activity.compose) }
            }
        }
        val jvmMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
            }
        }
        val jvmTest by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotlinx.coroutines.test)
            }
        }
    }
}

if (androidEnabled) {
    extensions.configure<com.android.build.gradle.LibraryExtension>("android") {
        namespace = "dev.hnm.workbench.ui"
        compileSdk = 36
        defaultConfig {
            minSdk = 31
        }
        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
    }
}

// `./gradlew :ui:run` launches the editor window (needs a display). The composables themselves are in
// commonMain and compile headlessly in CI, so the UI is build-verified even without a screen.
compose.desktop {
    application {
        mainClass = "dev.hnm.workbench.ui.MainKt"
        val versionName = providers.gradleProperty("hafx.versionName").get()
        jvmArgs += "-Dhafx.version=$versionName"
        nativeDistributions {
            // AppImage is jpackage's name for a plain application folder; CI packs it as the .tar.gz.
            targetFormats(TargetFormat.Deb, TargetFormat.AppImage, TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "HAfx Studio"
            packageVersion = versionName
            description = "Design haptic effects and the sounds that go with them"
            vendor = "A System of Cells"
            copyright = "Copyright 2026 Madhav Baliga"
            licenseFile.set(rootProject.file("LICENSE"))
            // java.desktop covers sound, dialogs and clipboard; coroutines and Skiko need the rest.
            modules("java.desktop", "java.logging", "jdk.unsupported")
            linux {
                packageName = "hafx-studio"
                // One icon per package, so the light tile; see docs/brand/.
                iconFile.set(project.file("src/jvmMain/resources/icons/hafx-studio-icon-light.png"))
                shortcut = true
                menuGroup = "AudioVideo;Audio;AudioVideoEditing"
                appCategory = "sound"
                debMaintainer = "haptics@asystemofcells.com"
            }
            windows {
                iconFile.set(project.file("packaging/hafx-studio.ico"))
                menu = true
                shortcut = true
                perUserInstall = true
                // Identifies the app across versions, so an update replaces the old one. Never change it.
                upgradeUuid = "5b0f5f0e-7d0b-4c56-9b1d-3c6c4b1f7a52"
            }
            macOS {
                iconFile.set(project.file("packaging/hafx-studio.icns"))
                bundleID = "dev.hnm.workbench.desktop"
            }
        }
    }
}
