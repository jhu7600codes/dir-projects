plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.pravdatv.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.pravdatv.app"
        // android tv 8+ and any phone from the last years
        minSdk = 26
        targetSdk = 34
        versionCode = 17
        versionName = "1.9.1"
        // phones and tv boxes are arm; x86_64 for the emulator
        // the shared day plans (supabase, the pravda_plans table in the teamtag project).
        // a publishable key: it can only read plans and add today's, the table's rls allows nothing else.
        buildConfigField("String", "PLANS_URL", "\"https://kicqdpzodcwiuzrdriie.supabase.co\"")
        buildConfigField("String", "PLANS_KEY", "\"sb_publishable_hwEmdxrj1_TsoUAzkeqxMA_K_nh5qBa\"")
        // tvs and phones are arm; the voice's native libs make every other abi expensive
        // -Pabis=x86_64 for an emulator build
        ndk { abiFilters += (findProperty("abis") as String?)?.split(",")?.toSet() ?: setOf("arm64-v8a", "armeabi-v7a") }
    }

    // the release key comes from the environment (the release workflow fills it from repo secrets);
    // without it a local release build is signed with the debug key so it still installs
    val releaseKey = System.getenv("PRAVDA_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKey != null) create("release") {
            storeFile = releaseKey
            storePassword = System.getenv("PRAVDA_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("PRAVDA_KEY_ALIAS")
            keyPassword = System.getenv("PRAVDA_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // no shrinking: the voice's jni and newpipe read classes by name
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // NewPipeExtractor uses java.time / nio
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        buildConfig = true
    }

    // the voice model is read straight from the apk
    androidResources {
        noCompress += "onnx"
    }

    packaging {
        // compressed in the apk (the voice's native libs are big), unpacked on install
        jniLibs.useLegacyPackaging = true
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }

    lint {
        // newpipe's rhino pulls in javax.script etc that android doesn't have; it never calls them
        disable += setOf("InvalidPackage", "MissingTranslation")
        abortOnError = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

android.testOptions.unitTests.isIncludeAndroidResources = true
android.testOptions.unitTests.all {
    // robolectric downloads its android jars itself; the mirror, since maven central rate-limits
    it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
}

dependencies {
    implementation(project(":core"))
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.4")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // playback: the stream urls go straight into exoplayer, no youtube player
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")

    // the built-in voice (works with no google tts, e.g. on sberbox): sherpa-onnx (apache 2.0,
    // from its github releases) runs the piper voice "denis" (cc0) in assets/tts; piper-phonemize
    // (gpl 3.0, espeak-ng inside) turns the text into phonemes
    implementation(files("libs/sherpa-onnx-2.0.4.aar"))
    implementation("com.github.csukuangfj.piper-phonemize:piper-phonemize:v1.6.1")

    testImplementation("junit:junit:4.13.2")
    // renders the screens to png on the jvm (./gradlew :app:testDebugUnitTest --tests '*ScreenShots*')
    testImplementation("org.robolectric:robolectric:4.14.1")
}
