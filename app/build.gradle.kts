plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Optional release signing: properties come from ~/.gradle/gradle.properties
// (outside the repository). Without them, the release APK stays unsigned.
val releaseStoreFile = providers.gradleProperty("vinarium.storeFile")
val releaseStorePassword = providers.gradleProperty("vinarium.storePassword")
val releaseKeyAlias = providers.gradleProperty("vinarium.keyAlias")
val releaseKeyPassword = providers.gradleProperty("vinarium.keyPassword")
val hasReleaseSigning = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
).all { it.isPresent }

android {
    namespace = "ch.cluf.vinarium"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "ch.cluf.vinarium"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "1.5.0"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFile.get())
                storePassword = releaseStorePassword.get()
                keyAlias = releaseKeyAlias.get()
                keyPassword = releaseKeyPassword.get()
            }
        }
    }

    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Dependency locking covers the app compile/runtime classpaths and the unit
// test classpaths. Android lint tool and other build-tool classpaths are
// deliberately excluded: they are not shipped in the APK and their transitive
// versions are controlled by the Android Gradle Plugin.
configurations.configureEach {
    // CameraX pulls Guava transitively; force the patched Android variant
    // (CVE-2026-102554 / GHSA-xxph-c9ww-hj94).
    resolutionStrategy.force("com.google.guava:guava:33.8.0-android")
    if (name.endsWith("CompileClasspath") || name.endsWith("RuntimeClasspath")) {
        resolutionStrategy.activateDependencyLocking()
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // Background Nextcloud sync (periodic + one-shot)
    implementation("androidx.work:work-runtime-ktx:2.12.0")

    // Barcode scanning (local, no external lookup)
    val cameraX = "1.7.0"
    implementation("androidx.camera:camera-core:$cameraX")
    implementation("androidx.camera:camera-camera2:$cameraX")
    implementation("androidx.camera:camera-lifecycle:$cameraX")
    implementation("androidx.camera:camera-view:$cameraX")
    implementation("com.google.zxing:core:3.6.0")

    testImplementation("junit:junit:4.13.2")
    // Real org.json on the JVM test classpath (main code uses Android's org.json).
    testImplementation("org.json:json:20261213")
}
