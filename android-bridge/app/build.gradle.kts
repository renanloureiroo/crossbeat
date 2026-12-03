import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.parcelize")
    id("com.squareup.wire")
}

// The Samsung Health Data SDK is distributed only as an AAR that cannot be committed.
// Drop it in app/libs/ (see README.md). Without it the app builds with a stub source
// that reports the SDK as missing.
val samsungAars = fileTree("libs") { include("samsung-health-data-api*.aar") }
val hasSamsungSdk = !samsungAars.isEmpty

// Release signing: the upload key lives outside the repository (~/.crossbeat/keys/keystore.properties
// with storeFile, storePassword, keyAlias, keyPassword). Without that file the release build is unsigned.
val keystoreProps = Properties().apply {
    val f = File(System.getProperty("user.home"), ".crossbeat/keys/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "dev.crossbeat.bridge"
    compileSdk = 37

    defaultConfig {
        // Must match wear/: the Wearable Data Layer only talks to the same package and signature.
        applicationId = "com.renanloureiroo.crossbeat"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("boolean", "HAS_SAMSUNG_SDK", hasSamsungSdk.toString())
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
            // R8 keeps the bundle under the Play Console browser upload limit.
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

    sourceSets {
        getByName("main") {
            kotlin.directories.add(if (hasSamsungSdk) "src/samsung/kotlin" else "src/samsungStub/kotlin")
        }
    }

    testOptions { unitTests.isReturnDefaultValues = true }
}

wire {
    sourcePath { srcDir("../../protocol/proto") }
    kotlin {}
}

dependencies {
    implementation("com.squareup.wire:wire-runtime:7.2.2")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")

    if (hasSamsungSdk) {
        implementation(samsungAars)
        // Runtime dependency of the Samsung Health Data SDK.
        implementation("com.google.code.gson:gson:2.15.0")
    }

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}
