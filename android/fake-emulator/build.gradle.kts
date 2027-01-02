// A stand-in emulator for the end-to-end device test. Opening it writes a GameCube save and a save
// state where Dolphin keeps them. Debug only, so it never ships.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
}

android {
    namespace = "io.github.theprismsystem.savehalla.fakeemulator"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        // The sync of the release build gives it the package of an emulator that build knows (scripts/device-test.sh).
        applicationId =
            providers
                .gradleProperty("savehalla.standIn")
                .getOrElse("io.github.theprismsystem.savehalla.fakeemulator")
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        lintConfig = rootProject.file("app/lint.xml")
    }
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) { it.enable = false }
}

kotlin {
    jvmToolchain(17)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt.yml"))
}
