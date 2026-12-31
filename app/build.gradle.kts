import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Opt in on a synchronized workspace where duplicate generated files can break D8.
val localSettings = Properties()
rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { localSettings.load(it) }
if (localSettings.getProperty("baduanjin.isolateBuild").toBoolean()) {
    layout.buildDirectory.set(rootProject.layout.projectDirectory.dir(".work/android-build.nosync"))
}

android {
    namespace = "com.sailorkong.baduanjin"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.sailorkong.baduanjin"
        minSdk = 28
        targetSdk = 35
        versionCode = 3
        versionName = "1.0.2"
        ndk { abiFilters += "arm64-v8a" }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    androidResources { noCompress += listOf("mp4", "task", "bin") }
    packaging.resources.excludes +=
        setOf("META-INF/AL2.0", "META-INF/LGPL2.1", "META-INF/DEPENDENCIES")
    buildTypes {
        release { isMinifyEnabled = false }
        create("pilot") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

ksp { arg("room.schemaLocation", file("schemas").path) }

// The public source tree intentionally omits the demonstration recording and generated templates.
// Keep local unit tests available in a clean checkout. Fail early if packaging a practice build.
val verifyCourseAssets by
    tasks.registering {
        val folder = layout.projectDirectory.dir("src/main/assets/generated")
        val video = layout.projectDirectory.file("src/main/res/raw/master.mp4")
        val required =
            listOf("full.task", "lite.task", "features.bin") + (1..8).map { "form$it.jpg" }
        doLast {
            val missing = required.filter { folder.file(it).asFile.length() == 0L }.toMutableList()
            if (video.asFile.length() == 0L) missing += "res/raw/master.mp4"
            check(missing.isEmpty()) {
                "Missing course files: $missing. Supply your local source video and run python tools/prepare.py (README.md)."
            }
        }
    }

tasks
    .matching {
        it.name in setOf("packageDebug", "packagePilot", "packageRelease", "packageReleaseBundle")
    }
    .configureEach { dependsOn(verifyCourseAssets) }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    val camera = "1.4.2"
    implementation("androidx.camera:camera-camera2:$camera")
    implementation("androidx.camera:camera-lifecycle:$camera")
    implementation("androidx.camera:camera-core:$camera")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    implementation("com.google.mediapipe:tasks-vision:0.10.26")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250107")
}
