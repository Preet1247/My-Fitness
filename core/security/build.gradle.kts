plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    // Evidence-status annotations (@Verified etc.) live in :core:protocol.
    implementation(project(":core:protocol"))
    implementation(libs.bouncycastle.bcprov)
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.platform.launcher)
}
