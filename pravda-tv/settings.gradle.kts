pluginManagement {
    repositories {
        google()
        // google's mirror of maven central first: central itself rate-limits busy ci machines
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // google's mirror of maven central first: central itself rate-limits busy ci machines
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        // NewPipeExtractor is only published on jitpack
        maven("https://jitpack.io") { content { includeGroupByRegex("com\\.github\\..*") } }
    }
}

rootProject.name = "pravda-tv"

// core: the tv clock, schedule, day planner, youtube catalog, news. plain kotlin, tested on the jvm.
include(":core")
// app: the android tv / phone app on top of core.
// include(":app")
