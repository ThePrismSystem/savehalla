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
        // libsu is published only on JitPack; nothing else may come from there.
        maven("https://jitpack.io") {
            content {
                includeGroup("com.github.topjohnwu.libsu")
            }
        }
    }
}

rootProject.name = "savehalla"
include(":core")
// The fuzzing image (.clusterfuzzlite/build.sh) has no Android SDK, so it builds only :core.
if (System.getenv("SAVEHALLA_CORE_ONLY") == null) {
    include(":app")
    include(":fake-emulator")
}
