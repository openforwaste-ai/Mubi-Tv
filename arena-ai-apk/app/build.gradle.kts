import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
}

// Optional release signing: create keystore.properties (see README) in the
// project root. Without it the release build is left unsigned and the debug
// build (signed with the standard debug key) is the sideloadable one.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        FileInputStream(keystorePropertiesFile).use { load(it) }
    }
}
fun keystoreValue(key: String): String? =
    keystoreProperties.getProperty(key)?.trim()?.takeIf { it.isNotBlank() }

android {
    namespace = "com.openforwaste.arenaai"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.openforwaste.arenaai"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        create("release") {
            val storeFilePath = keystoreValue("storeFile")
            if (storeFilePath != null) {
                storeFile = rootProject.file(storeFilePath)
                storePassword = keystoreValue("storePassword")
                keyAlias = keystoreValue("keyAlias")
                keyPassword = keystoreValue("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            // Debug builds are always signed with the standard Android debug
            // key, so the APK produced by CI installs as-is when sideloaded.
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// The app uses only the Android framework (Activity + WebView): no libraries.
dependencies {
}
