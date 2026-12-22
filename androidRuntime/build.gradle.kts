plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.kotlinAndroid)
}
android {
    namespace = "dev.hnm.workbench.runtime"
    compileSdk = 36
    defaultConfig { minSdk = 31; testInstrumentationRunner = "android.test.InstrumentationTestRunner" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    androidTestCompileOnly(files(
        "${android.sdkDirectory}/platforms/android-36/optional/android.test.runner.jar",
        "${android.sdkDirectory}/platforms/android-36/optional/android.test.base.jar",
    ))
    api(project(":core"))
    api(libs.kotlinx.coroutines.core)
}
