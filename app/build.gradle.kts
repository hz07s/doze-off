import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// Signing of the published version. The file and the key never go in the repository.
val signingFile = rootProject.file("keystore.properties")
val signing = Properties().apply { if (signingFile.exists()) signingFile.inputStream().use(::load) }

android {
    namespace = "app.dozeoff"
    // The interface asks for it (Compose 1.13). It only affects compiling.
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "app.dozeoff"
        minSdk = 26
        // On purpose, see docs/decisiones.md (D2): from 29 on, Android does not let an app turn the Wi-Fi off.
        targetSdk = 28
        versionCode = 100
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    androidResources { localeFilters += listOf("es", "en") }
    signingConfigs {
        if (signingFile.exists()) create("published") {
            storeFile = rootProject.file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without your own key, the debug one: good for testing on your phone, not for publishing.
            signingConfig = signingConfigs.getByName(if (signingFile.exists()) "published" else "debug")
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Starts the real screens in the JVM, with the oldest and the newest Android.
    testOptions { unitTests.isIncludeAndroidResources = true }
    lint {
        // The low targetSdk is the reason this app works; it is not for Google Play.
        disable += listOf("ExpiredTargetSdkVersion", "OldTargetApi")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":system"))
    implementation(project(":ui"))
    implementation(libs.activity.compose)
    implementation(libs.splash)
    testImplementation(libs.junit)
    testImplementation(libs.androidx.junit)
    testImplementation("org.robolectric:robolectric:4.18.1")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.uiautomator)
}
