plugins {
    id("com.android.library") version "8.9.1"
    id("org.jetbrains.kotlin.android") version "2.1.20"
}

android {
    namespace = "app.inthisapp.press"
    compileSdk = 35
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies { compileOnly("org.godotengine:godot:4.5.1.stable") }

// ./gradlew press builds the aar and drops it into the godot project
tasks.register<Copy>("press") {
    dependsOn("assembleRelease")
    from(layout.buildDirectory.file("outputs/aar/storypress-release.aar"))
    into("../addons/storypress/bin")
}
