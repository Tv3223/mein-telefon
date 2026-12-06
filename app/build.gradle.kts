import java.util.Properties

plugins {
    id("com.android.application")
}

// Eigener Signaturschlüssel (nicht im Git!). Ohne ihn können später keine Updates installiert werden.
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "de.meintelefon.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.meintelefon.app"
        minSdk = 30
        targetSdk = 36
        versionCode = 3
        versionName = "1.3"
    }

    signingConfigs {
        create("release") {
            if (keyProps.isNotEmpty()) {
                storeFile = rootProject.file(keyProps.getProperty("storeFile"))
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Kleiner und schneller für ältere Handys (z. B. Redmi Note 10)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
