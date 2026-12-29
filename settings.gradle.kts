pluginManagement {
    repositories {
        google {
            content {
                includeGroup("com.google.testing.platform")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.google\\.android.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex(
                    "com\\.google\\.(android|mediapipe|mlkit|firebase|oboe|testing).*"
                )
                includeGroup("org.tensorflow")
                includeGroup("com.google.ai.edge.litert")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "BaduanjinCoach"

include(":app")
