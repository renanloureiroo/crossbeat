plugins {
    id("com.android.application")
}

android {
    namespace = "dev.crossbeat.notifier"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.crossbeat.notifier"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
