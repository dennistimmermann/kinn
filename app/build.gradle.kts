plugins {
    id("com.android.application") version "8.10.1"
    id("org.jetbrains.kotlin.android") version "2.1.20"
}
android {
    namespace = "studio.facta.chin"
    compileSdk = 36
    defaultConfig {
        applicationId = "studio.facta.chin"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
}
