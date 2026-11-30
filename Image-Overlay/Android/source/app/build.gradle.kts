plugins {
    id("com.android.application")
}

// Release signing: GitHub Actions turns the repo's SIGNING_KEY secret into a file and passes its
// path here, so every build is signed with the same key and new versions install over old ones.
// Without it (for example when building on your own computer) the debug key is used instead.
val releaseKeystore = System.getenv("SIGNING_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }

android {
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("SIGNING_PASSWORD")
                keyAlias = "release"
                keyPassword = System.getenv("SIGNING_PASSWORD")
            }
        }
    }

    namespace = "com.example.imageoverlay"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.imageoverlay"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "1.5.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // AGP 9 built-in Kotlin uses compileOptions.targetCompatibility as its
    // default JVM target, so no separate Kotlin compiler configuration is needed.
}
