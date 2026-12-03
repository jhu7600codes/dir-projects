pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "deragade"
// :core is plain kotlin/jvm: the whole game (logic, drawing, music, editor, online).
// :app is the android shell, :desktop the linux one. both just plug in drawing,
// audio, input and storage.
include(":core")
include(":desktop")
include(":app")
