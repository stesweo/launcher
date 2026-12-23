plugins {
    id("com.android.application")
    kotlin("android") version "1.9.24"
}

val ks: String? = System.getenv("KEYSTORE_PATH")

android {
    namespace = "life.furrer.l9"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.qinlauncher"
        minSdk = 30
        targetSdk = 34
        versionCode = (project.findProperty("versionCode") ?: "1").toString().toInt()
        versionName = (project.findProperty("versionName") ?: "1.0").toString()
    }

    if (ks != null) {
        signingConfigs {
            create("release") {
                storeFile = file(ks)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                rootProject.file("proguard-rules.pro"),
            )
            signingConfig = signingConfigs.getByName(if (ks != null) "release" else "debug")
            // Reproducible builds: don't embed the local git working-copy's VCS metadata (commit
            // hash etc.), since a from-source rebuild elsewhere wouldn't reproduce it identically.
            vcsInfo {
                include = false
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // AGP embeds a signed "dependency metadata" block for Google Play's dependency-transparency
    // feature by default. It's irrelevant off Play and F-Droid's scanner flags it as an
    // unexpected extra signing block, so it's disabled here.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(project(":core"))
}
