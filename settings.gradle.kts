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
        // Only the Tesseract OCR library comes from JitPack.
        maven("https://jitpack.io") { content { includeGroup("cz.adaptech.tesseract4android") } }
    }
}

rootProject.name = "DroidExplorer"

include(":app")
include(":core:capabilities")
include(":ui:design")
include(":feature:files")
include(":feature:tools")
include(":storage:api")
include(":storage:local")
include(":storage:archive")
include(":storage:network")
