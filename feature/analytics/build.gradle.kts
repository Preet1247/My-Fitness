plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "org.openband.companion.feature.analytics"
    buildFeatures { compose = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            // Compose test activity (ui-test-manifest) is debug-only, so screenshot tests run on debug variants only.
            all { t -> if (t.name.contains("Release")) t.exclude("**/ChartScreenshotTest*") }
        }
    }
}

roborazzi {
    // Chart screenshots are written to docs/screenshots/charts/{light,dark}; see ChartScreenshotTest.
    outputDir.set(rootProject.layout.projectDirectory.dir("docs/screenshots/charts"))
}

dependencies {
    api(project(":feature:health"))
    api(project(":core:designsystem"))
    api(project(":core:database"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
