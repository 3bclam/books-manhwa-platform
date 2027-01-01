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
        google()
        mavenCentral()
    }
}

rootProject.name = "BooksManhwaPlatform"

include(":app")
include(":core:model")
include(":core:common")
include(":core:network")
include(":core:security")
include(":core:designsystem")
include(":database")
include(":extensions:api")
include(":extensions:runtime")
include(":repository")
include(":downloads")
include(":reader-pdf")
include(":reader-comics")
include(":reader-epub")
