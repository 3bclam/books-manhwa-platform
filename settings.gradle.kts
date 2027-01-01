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

// Phase 1 active modules. Subsequent phase modules remain as architecture charters
// until their respective phase starts (Phases 2–6).
include(":app")
include(":core:model")
include(":core:common")
include(":core:network")
include(":core:designsystem")
include(":database")
