plugins {
    kotlin("jvm")
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":core"))
}

application {
    mainClass.set("com.deragade.desktop.MainKt")
}

val gameVersion = "0.6.0"

/** one runnable jar with core + kotlin stdlib inside: `java -jar deragade.jar` */
val fatJar by tasks.registering(Jar::class) {
    archiveFileName.set("deragade.jar")
    destinationDirectory.set(layout.buildDirectory.dir("dist"))
    manifest { attributes["Main-Class"] = "com.deragade.desktop.MainKt" }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({ configurations.runtimeClasspath.get().filter { it.name.endsWith(".jar") }.map { zipTree(it) } })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/**/module-info.class")
}

/** debian/ubuntu package: depends on a jre, adds a launcher, menu entry and icon */
val packageDeb by tasks.registering(Exec::class) {
    dependsOn(fatJar)
    workingDir = projectDir
    commandLine("bash", "packaging/build-deb.sh", gameVersion,
        layout.buildDirectory.file("dist/deragade.jar").get().asFile.absolutePath,
        layout.buildDirectory.dir("dist").get().asFile.absolutePath)
}
