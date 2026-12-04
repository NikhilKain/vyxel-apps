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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // GPlayApi is published to JitPack and nowhere else — it is not on Maven
        // Central under any coordinate. Scoped to the one group so a typo in a
        // dependency elsewhere cannot silently pull an unreviewed build from here.
        maven("https://jitpack.io") {
            content { includeGroup("com.gitlab.AuroraOSS") }
        }
    }
}

rootProject.name = "Vyxel Apps"
include(":app")
 