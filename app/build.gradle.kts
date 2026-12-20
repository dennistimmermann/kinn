plugins {
    id("com.android.application") version "9.5.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

android {
    namespace = "studio.facta.chin"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "studio.facta.chin"
        minSdk = 34
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0-alpha"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    // Same app either way; only the Settings tip row differs (src/play: Google Play Billing, src/github: Ko-fi link).
    flavorDimensions += "store"
    productFlavors {
        create("play") { dimension = "store" }
        create("github") { dimension = "store" }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    "playImplementation"("com.android.billingclient:billing:9.2.1")
    androidTestImplementation("androidx.test:runner:1.7.0")
}
