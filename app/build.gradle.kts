import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.wallosapp.android"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.wallosapp.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    // Release signing. Without a key the release build is left unsigned.
    // 1. CI (GitHub Releases): WALLOS_KEYSTORE (a file path), WALLOS_KEYSTORE_PASSWORD,
    //    WALLOS_KEY_ALIAS and WALLOS_KEY_PASSWORD, from the repository's secrets.
    // 2. Locally: the Google Play upload key in .cache/release, outside git.
    val upload = rootProject.file(".cache/release/upload.properties")
    val ciKeystore = System.getenv("WALLOS_KEYSTORE")
    if (ciKeystore != null) {
        signingConfigs.create("release") {
            storeFile = file(ciKeystore)
            storePassword = System.getenv("WALLOS_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("WALLOS_KEY_ALIAS")
            keyPassword = System.getenv("WALLOS_KEY_PASSWORD")
        }
    } else if (upload.exists()) {
        val keys = Properties().apply { upload.inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = rootProject.file(".cache/release/" + keys.getProperty("file"))
            storePassword = keys.getProperty("password")
            keyAlias = keys.getProperty("alias")
            keyPassword = keys.getProperty("password")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    bundle {
        // Any language can be chosen in the app, so all of them ship.
        language { enableSplit = false }
    }

    androidResources {
        // Lists the languages for Android's per-app language setting.
        generateLocaleConfig = true
    }

    buildFeatures {
        compose = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.core.splashscreen)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.coil.svg)
    implementation(libs.work.runtime)
    implementation(libs.androidx.browser)
}
