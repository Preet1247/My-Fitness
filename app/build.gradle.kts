plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.openband.companion"

    defaultConfig {
        applicationId = "org.openband.companion" // placeholder
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-pre-alpha"
    }

    flavorDimensions += "network"
    productFlavors {
        create("offline") {
            dimension = "network"
            buildConfigField("boolean", "INTERNET_CAPABLE", "false")
        }
        create("online") {
            dimension = "network"
            applicationIdSuffix = ".online"
            versionNameSuffix = "-online"
            buildConfigField("boolean", "INTERNET_CAPABLE", "true")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signing: the release key is created by the user and never committed.
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core:privacy"))
    implementation(project(":core:bluetooth"))
    implementation(project(":core:database"))
    implementation(project(":feature:dashboard"))
    implementation(project(":feature:devices"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:backup"))
    // Only the online flavor may contain the network gateway.
    "onlineImplementation"(project(":core:network"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
}
