plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "org.dynablocks"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.dynablocks"
        minSdk = 33
        targetSdk = 35
        versionCode = 25
        versionName = "1.14.12-EXP"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.10.1")
    // document-start script injection + origin-locked web message listener
    implementation("androidx.webkit:webkit:1.13.0")
}
