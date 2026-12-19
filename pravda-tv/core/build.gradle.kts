plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    api("com.squareup.okhttp3:okhttp:4.12.0")
    // youtube without the youtube player, like newpipe / pipepipe
    api("com.github.teamnewpipe:NewPipeExtractor:v0.27.2")

    testImplementation("junit:junit:4.13.2")
}

// ./gradlew :core:guide prints today's real plan for every channel (hits youtube)
tasks.register<JavaExec>("guide") {
    group = "pravda"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.pravdatv.core.GuideMainKt")
    workingDir = rootProject.projectDir
    jvmArgs("-Dstdout.encoding=UTF-8", "-Dfile.encoding=UTF-8")
    args = (project.findProperty("sources") as String?)?.split(",") ?: emptyList()
}

tasks.register<JavaExec>("probe") {
    group = "pravda"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.pravdatv.core.StreamProbeKt")
    jvmArgs("-Dstdout.encoding=UTF-8")
    args = (project.findProperty("video") as String?)?.split(",") ?: emptyList()
}
