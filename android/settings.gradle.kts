pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // Modüller kendi repository'lerini tanımlayamaz; hepsi buradan gelir.
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "GormeAsistani"

include(":app")
include(":core")
include(":audio")
include(":perception")
include(":perception-arcore")
include(":navigation")
include(":transit")
