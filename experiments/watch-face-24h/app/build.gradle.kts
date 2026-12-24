plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// A throwaway test, apart from Omni Watch: its own package name and key, so installing it cannot touch the
// punch-clock and wake alarms. Built by build.sh, which first puts the watch face APK into the assets.
android {
    namespace = "app.omnitask.facetest"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.omnitask.facetest"
        minSdk = 34
        targetSdk = 36
        versionCode = (System.getenv("FACE_VERSION") ?: "1").toInt()
        versionName = "test-${System.getenv("FACE_VERSION") ?: "1"}"
    }

    signingConfigs {
        create("test") {
            storeFile = rootProject.file("keys/app.jks")
            storePassword = "facetest"
            keyAlias = "k"
            keyPassword = "facetest"
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs["test"] }
    }
    androidResources { noCompress += "apk" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.2.1")
    implementation("androidx.wear.watchfacepush:watchfacepush:1.0.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
