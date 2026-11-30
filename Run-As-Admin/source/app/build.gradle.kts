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

    namespace = "com.runasadmin"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.runasadmin"
        // Android 11+: Shizuku can start itself over wireless debugging from Android 11.
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "0.1-beta"
    }

    buildTypes {
        release {
            // Shrunk to keep the APK and the always-running watcher as small as possible.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        checkReleaseBuilds = false
    }
}

dependencies {
    // Shizuku: run privileged (shell / root) operations. Also works with Sui on rooted phones.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // Lets us read the system's hidden transaction codes (setActivityController etc.).
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")
}
