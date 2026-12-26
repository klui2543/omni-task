plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The watch app only rings: the wake alarm and the punch clock reminders the phone sends. Wear OS pairs the two by package name and
// signing key, so it has the phone's applicationId and is signed with the same release key.
android {
    namespace = "app.omnitask.wear"
    // 36 for Watch Face Push (Wear OS 6), which puts the calendar face on the watch.
    compileSdk = 36

    defaultConfig {
        applicationId = "app.omnitask"
        // Wear OS 3, the oldest a Galaxy Watch 4 or later runs.
        minSdk = 30
        // Not 34: from there Android lets only apps with a special access turn the screen on by themselves
        // (REQUIRE_TURN_SCREEN_ON_PERMISSION), which the punch reminder does when its screen stays dark.
        targetSdk = 33
        val build = (System.getenv("OMNI_BUILD_NUMBER") ?: "1").toInt()
        versionCode = build
        versionName = "0.2.$build"
    }

    val releaseKeystore = System.getenv("OMNI_KEYSTORE_FILE")
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("OMNI_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("OMNI_KEY_ALIAS")
                keyPassword = System.getenv("OMNI_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    lint {
        // Google Play's rule; this app is installed from a file.
        disable += "ExpiredTargetSdkVersion"
    }

    // The watch reads the face out of the app as a file.
    androidResources { noCompress += "apk" }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // The build's log says why a test failed, as the phone's does.
        unitTests.all { it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // The punch clock's rounds, words and what the two apps send each other (PunchWatch).
    implementation(project(":shared"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("com.google.android.gms:play-services-wearable:18.2.0")
    // The calendar watch face: its picture (DialPicture), and putting it on the watch (FaceActivity).
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.2.1")
    implementation("androidx.wear.watchfacepush:watchfacepush:1.0.0")
    // The widget of tasks and events (AgendaTile).
    implementation("androidx.wear.tiles:tiles:1.4.1")
    implementation("androidx.wear.protolayout:protolayout:1.2.1")
    implementation("androidx.concurrent:concurrent-futures:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    // The complications library brings one too old for asking a permission the way FaceActivity does.
    implementation("androidx.fragment:fragment:1.8.5")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.wear.tiles:tiles-renderer:1.4.1")
    // A test finds a library's own styles only when the debug app has them; the released app goes without.
    debugRuntimeOnly("androidx.wear.tiles:tiles-renderer:1.4.1")
}
