plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "org.openband.companion.core.bluetooth"
    // BuildConfig.DEBUG gates BleLog: no Bluetooth logging at all in release builds.
    buildFeatures { buildConfig = true }
    testOptions { unitTests { isReturnDefaultValues = true } }
}

dependencies {
    api(project(":core:privacy")) // BluetoothStatus
    implementation(project(":core:protocol")) // @Unverified markers
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
}
