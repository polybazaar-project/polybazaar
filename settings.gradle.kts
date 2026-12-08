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
        // Reown AppKit (#558) needs libraries published only on JitPack. Limited to their
        // groups, so no other dependency can be resolved from it.
        maven("https://jitpack.io") {
            content {
                includeGroup("com.walletconnect.Scarlet")
                includeGroup("com.github.alexzhirkevich")
                includeGroup("com.github.multiformats")
            }
        }
    }
}

rootProject.name = "PolyBazaar"
include(":app")
 