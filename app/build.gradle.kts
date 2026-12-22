import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Properties

plugins {
    id("com.android.application") version "9.5.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

android {
    namespace = "com.tmrmn.kinn"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.tmrmn.kinn"
        minSdk = 34
        targetSdk = 36
        // Build number yyMMddHH (UTC) from the build time: always rising, nothing to bump by hand (Dennis, 2026-12-22).
        versionCode = LocalDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyMMddHH")).toInt()
        versionName = "1.1.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    // Debug builds install beside the Play or GitHub version, with their own settings and name (Kinn Dev).
    buildTypes.getByName("debug") { applicationIdSuffix = ".debug" }
    buildTypes.getByName("release") {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
    }
    // Upload key from outside the repo (ARCHITECTURE.md, Release signing); without the file release builds stay unsigned.
    val upload = File(System.getenv("KINN_UPLOAD_PROPERTIES") ?: "${System.getProperty("user.home")}/.android/kinn-upload.properties")
    if (upload.exists()) {
        val key = Properties().apply { upload.inputStream().use(::load) }
        signingConfigs.create("upload") {
            storeFile = upload.resolveSibling(key.getProperty("storeFile"))
            storePassword = key.getProperty("storePassword")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("keyPassword")
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("upload")
    }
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
    // Material's dynamic colours (public API) for the wallpaper colours' swatches; Compose Material3 has none for a seed.
    implementation("com.google.android.material:material:1.14.0")
    "playImplementation"("com.android.billingclient:billing:9.2.1")
    androidTestImplementation("androidx.test:runner:1.7.0")
    testImplementation("junit:junit:4.13.2")
}
