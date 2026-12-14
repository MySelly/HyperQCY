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
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Miuix resolves from Maven Central. The ZeroUI kit (the only unpublished
        // dependency) is vendored under libs/m2 so the project builds on any machine and in CI.
        maven {
            url = uri("libs/m2")
            content {
                includeGroupByRegex("com\\.zeroui.*")
            }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "HyperQCY"

include(":app")
include(":core:protocol")
include(":core:bluetooth")
include(":ui:designsystem")
