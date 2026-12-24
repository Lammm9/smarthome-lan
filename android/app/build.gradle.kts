import org.gradle.api.tasks.Exec

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val rustProjectDir = rootProject.projectDir.resolve("../")
val ffiCrateDir = rustProjectDir.resolve("ffi-android")
val generatedBindingsDir = layout.buildDirectory.dir("generated/source/uniffi/java").get().asFile
val jniLibsDir = file("src/main/jniLibs")

android {
    namespace = "com.smarthome.lan"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.smarthome.lan"
        minSdk = 26 // Android 8.0+: needed for modern TLS-free raw socket/mDNS APIs we rely on
        targetSdk = 35
        versionCode = 5
        versionName = "0.3.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        getByName("main") {
            java.srcDir(generatedBindingsDir)
        }
    }

    // The app only ever needs local-network access; no INTERNET permission
    // is declared in the manifest at all (see AndroidManifest.xml) — this
    // is the structural guarantee behind "zero external cloud traffic",
    // not just something asserted in code.
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.security:security-crypto:1.1.0-alpha06") // EncryptedFile for local keys/tokens at rest
    implementation("net.java.dev.jna:jna:5.15.0@aar") // JNA runtime used by uniffi Kotlin bindings
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

// ---------------------------------------------------------------------
// Rust core integration
//
// Two tasks bridge the Rust workspace into this Gradle build:
//
// 1. `cargoNdkBuild` cross-compiles `smarthome-ffi-android` for every
//    target Android ABI with cargo-ndk and drops the resulting .so files
//    straight into src/main/jniLibs/<abi>/, where AGP picks them up
//    automatically.
// 2. `uniffiGenerateKotlin` runs the crate's own `uniffi-bindgen` binary
//    against the freshly built library to emit the Kotlin bindings
//    (`uniffi.smarthome_ffi.*`) that the UI code in this module imports.
//
// Both require `rustup target add` for the Android triples and
// `cargo install cargo-ndk` once per machine — see /README.md at the repo
// root for the full one-time setup.
// ---------------------------------------------------------------------

val androidAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")

tasks.register<Exec>("cargoNdkBuild") {
    workingDir = rustProjectDir
    val abiArgs = androidAbis.flatMap { listOf("-t", it) }
    commandLine(listOf("cargo", "ndk") + abiArgs + listOf(
        "-o", jniLibsDir.absolutePath,
        "build", "--release", "-p", "smarthome-ffi-android"
    ))
}

// uniffi-bindgen reads a library built for this machine; cargo-ndk only
// produces the Android ones.
tasks.register<Exec>("cargoHostBuild") {
    workingDir = rustProjectDir
    commandLine("cargo", "build", "--release", "-p", "smarthome-ffi-android")
}

tasks.register<Exec>("uniffiGenerateKotlin") {
    dependsOn("cargoNdkBuild", "cargoHostBuild")
    workingDir = ffiCrateDir
    doFirst { generatedBindingsDir.mkdirs() }
    val hostLib = when {
        org.gradle.internal.os.OperatingSystem.current().isMacOsX ->
            rustProjectDir.resolve("target/release/libsmarthome_ffi.dylib")
        org.gradle.internal.os.OperatingSystem.current().isWindows ->
            rustProjectDir.resolve("target/release/smarthome_ffi.dll")
        else -> rustProjectDir.resolve("target/release/libsmarthome_ffi.so")
    }
    commandLine(
        "cargo", "run", "--bin", "uniffi-bindgen", "--",
        "generate", "--library", hostLib.absolutePath,
        "--language", "kotlin",
        "--out-dir", generatedBindingsDir.absolutePath
    )
}

tasks.named("preBuild") {
    dependsOn("uniffiGenerateKotlin")
}
