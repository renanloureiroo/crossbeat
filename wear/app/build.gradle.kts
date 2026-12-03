import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.squareup.wire")
}

// Release signing: the upload key lives outside the repository (~/.crossbeat/keys/keystore.properties
// with storeFile, storePassword, keyAlias, keyPassword). Without that file the release build is unsigned.
val keystoreProps = Properties().apply {
    val f = File(System.getProperty("user.home"), ".crossbeat/keys/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "dev.crossbeat.wear"
    // Galaxy Watch8 on One UI 9 Watch: Wear OS 7, Android 17 (API 37).
    compileSdk = 37

    defaultConfig {
        // Must match android-bridge: the Wearable Data Layer only talks to the same package and signature.
        applicationId = "com.renanloureiroo.crossbeat"
        minSdk = 33
        targetSdk = 37
        // The watch and the phone app share one applicationId on Google Play, so their version
        // codes must differ: the watch uses 100000 + n.
        versionCode = 100005
        versionName = "0.1.4"
    }

    signingConfigs {
        if (keystoreProps.containsKey("storeFile")) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 keeps the bundle under the Play Console browser upload limit and the APK small on the watch.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions { unitTests.isReturnDefaultValues = true }
}

wire {
    sourcePath { srcDir("../../protocol/proto") }
    kotlin {}
}

dependencies {
    // Protocol (generated from ../protocol/proto by the Wire plugin)
    implementation("com.squareup.wire:wire-runtime:7.2.2")

    // Core and lifecycle
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-service:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
    implementation("androidx.concurrent:concurrent-futures-ktx:1.3.0")

    // UI: Compose for Wear OS, tiles and complications
    implementation("androidx.wear.compose:compose-material3:1.7.2")
    implementation("androidx.wear.compose:compose-foundation:1.7.2")
    implementation("androidx.wear.compose:compose-navigation:1.7.2")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.wear.tiles:tiles:1.6.2")
    implementation("androidx.wear.protolayout:protolayout:1.4.2")
    implementation("androidx.wear.protolayout:protolayout-material3:1.4.2")
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.3.0")

    // Storage
    implementation("androidx.datastore:datastore-preferences:1.3.0")

    // Health and Data Layer
    implementation("androidx.health:health-services-client:1.1.0")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}
