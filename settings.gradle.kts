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
        // Miuix is consumed from the local checkout in /home/yusuf/miuix.
        // Publish it once with (Android artifact only, keeps memory bounded):
        //   cd /home/yusuf/miuix && ./gradlew :miuix-ui:publishAndroidPublicationToMavenLocal ...
        // See README for the full command.
        mavenLocal {
            content {
                includeGroupByRegex("top\\.yukonga\\.miuix\\.kmp.*")
                // ZeroUI kit is consumed from the local checkout in /home/yusuf/ZeroUI.
                // Publish it once with:
                //   cd ~/ZeroUI && ./gradlew :kit:publishToMavenLocal -Pzeroui.version=0.1.0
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
include(":hyperos:protocol", ":hyperos:integration", ":hyperos:system-module")

project(":hyperos:protocol").projectDir = file("hyperos/protocol")
project(":hyperos:integration").projectDir = file("hyperos/integration")
project(":hyperos:system-module").projectDir = file("hyperos/system-module")
