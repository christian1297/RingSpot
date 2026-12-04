plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.christian1297.ringspot"
    // Android 17 with minor version 37.2 (same toolchain as PairSpot)
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.christian1297.ringspot"
        minSdk = 36
        targetSdk = 37
        // The release workflow sets both from the tag, so every release installs as an update.
        versionCode = System.getenv("RINGSPOT_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("RINGSPOT_VERSION_NAME") ?: "0.1.0"
        manifestPlaceholders["appLabel"] = "RingSpot"
        // Debug tools (DebugTools.kt): never in release builds.
        buildConfigField("boolean", "DEBUG_TOOLS", "false")
    }

    buildTypes {
        debug {
            // Local test builds live next to the release version and never clash with its signature.
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            manifestPlaceholders["appLabel"] = "RingSpot Dev"
            // DEBUG TOOLS SWITCH: set to "false" to turn them off in test builds as well.
            buildConfigField("boolean", "DEBUG_TOOLS", "true")
        }
        // Built unsigned. The release workflow signs it in a separate job with the permanent key,
        // which exists only as a GitHub secret (SPEC 11.2) and never reaches the Gradle build.
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Test build for the phone: optimized like release (R8, not debuggable), because Compose
        // runs much slower in a debuggable build (animations jerked there). Same package and debug
        // key as the debug build, so it replaces it and keeps its data.
        create("dev") {
            initWith(getByName("release"))
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            manifestPlaceholders["appLabel"] = "RingSpot Dev"
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("boolean", "DEBUG_TOOLS", "true")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.core:core-ktx:1.19.0")
    // Geofencing (proprietary Google Play services client library, see THIRD_PARTY_NOTICES.md)
    implementation("com.google.android.gms:play-services-location:21.3.0")

    testImplementation("junit:junit:4.13.2")
}
