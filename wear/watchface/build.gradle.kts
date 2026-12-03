import java.util.Properties

plugins {
    id("com.android.application")
}

// Watch face "Crossbeat" in Watch Face Format (spec 006, US3, FR-006): resources only, no code.
// Release signing: the upload key lives outside the repository (~/.crossbeat/keys/keystore.properties
// with storeFile, storePassword, keyAlias, keyPassword). Without that file the release build is unsigned.
val keystoreProps = Properties().apply {
    val f = File(System.getProperty("user.home"), ".crossbeat/keys/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    // No sources here: skip AGP's built-in Kotlin.
    enableKotlin = false
    namespace = "dev.crossbeat.watchface"
    compileSdk = 37

    defaultConfig {
        // Google Play does not accept a watch face in the same bundle as app logic, so the face
        // has its own id next to the watch app (com.renanloureiroo.crossbeat).
        applicationId = "com.renanloureiroo.crossbeat.watchface"
        // Watch Face Format version 1 (see the manifest) runs from Wear OS 4, API 33.
        minSdk = 33
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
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
        // Minify drops the generated classes, so the APK matches android:hasCode="false".
        // Resource shrinking stays off: the format reads resources by name.
        debug {
            isMinifyEnabled = true
            isShrinkResources = false
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = false
        }
    }
}
