plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "app.dozeoff.ui"
    // Compose 1.13 asks for 37.1 or later. It only affects compiling, not what the app may do.
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 26 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // The screens are tested in the JVM with Robolectric, which needs the real resources.
    testOptions { unitTests.isIncludeAndroidResources = true }
}

// Draws the screens to ui/build/captures: scripts/gradle.sh :ui:testDebugUnitTest -Pcaptures
tasks.withType<Test>().configureEach {
    if (project.hasProperty("captures")) {
        systemProperty("captures", layout.buildDirectory.dir("captures").get().asFile.path)
        outputs.upToDateWhen { false }
    }
    maxHeapSize = "1536m"
}

dependencies {
    api(project(":core"))
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.compose.material3)
    implementation(libs.compose.preview)
    debugImplementation(libs.compose.tooling)
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.compose)
    testImplementation(libs.junit)
    testImplementation(libs.compose.test)
    testImplementation(libs.androidx.junit)
    testImplementation("org.robolectric:robolectric:4.18.1")
    debugImplementation(libs.compose.test.manifest)
}
