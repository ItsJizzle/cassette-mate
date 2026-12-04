plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The release key never lives in the repo. GitHub Actions decodes it from a secret into a temp file
// and passes its path and passwords in through these environment variables.
val keystorePath: String? = System.getenv("CM_KEYSTORE")

android {
    namespace = "app.cassettemate"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.cassettemate"
        minSdk = 29
        targetSdk = 35
        // CI passes -Pvc (always rising, so updates install over the top) and -Pvn (from the release tag)
        versionCode = (project.findProperty("vc") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("vn") as String?) ?: "0.0.0-local"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storeType = "pkcs12"
                storePassword = System.getenv("CM_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CM_KEY_ALIAS")
                keyPassword = System.getenv("CM_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        // test builds install alongside the released app (their own name and ID) instead of clashing with its signature
        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        // like a release (compiled, not debuggable) but installs as the dev app: for measuring speed and battery
        create("bench") {
            initWith(getByName("debug"))
            isDebuggable = false
            matchingFallbacks += listOf("debug")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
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
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Picture tests draw the cassette to PNGs from local test covers (never in the repo).
            // Run them with: ./gradlew testDebugUnitTest -Prenders
            if (project.hasProperty("renders")) {
                it.systemProperty("covers", rootProject.file("mockups/covers/fetched").absolutePath)
                it.systemProperty("renders", layout.buildDirectory.dir("renders").get().asFile.absolutePath)
                // made-up cassette fronts: a folder of covers and logos, given with -Pinserts=/path
                (project.findProperty("inserts") as String?)?.let { p -> it.systemProperty("inserts", p) }
                (project.findProperty("layouts") as String?)?.let { p -> it.systemProperty("layouts", p) }
                (project.findProperty("deck") as String?)?.let { p -> it.systemProperty("deck", p) }
                (project.findProperty("caseCover") as String?)?.let { p -> it.systemProperty("caseCover", p) }
            } else {
                it.exclude("**/RenderShots*"); it.exclude("**/CaseShots*"); it.exclude("**/InsertShots*"); it.exclude("**/KeyBarShots*")
            }
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    // the app's own player: gapless, background playback with its own media session
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    // touch tests (pinch, drag, tap) for the art viewer, run under Robolectric
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
}
