plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kover)
}

android {
    namespace = "io.github.theprismsystem.savehalla"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        applicationId = "io.github.theprismsystem.savehalla"
        minSdk = 30
        targetSdk = 36
        // The release workflow passes the version its tag names (scripts/release-version.sh).
        versionCode = providers.gradleProperty("savehalla.versionCode").map(String::toInt).getOrElse(1)
        versionName = providers.gradleProperty("savehalla.versionName").getOrElse("0.0.0")
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        lintConfig = file("lint.xml")
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // The core module's coverage counts in this report.
    kover(project(":core"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt.yml"))
}

kover {
    reports {
        filters {
            excludes {
                annotatedBy(
                    "io.github.theprismsystem.savehalla.DeviceOnly",
                    "androidx.compose.runtime.Composable",
                )
                classes("*.BuildConfig", "*.R", "*.R\$*", "*.ComposableSingletons*")
                // Drawing only: design tokens, composables and the helpers they draw with. Logic
                // lives in core, where unit tests reach it.
                packages("io.github.theprismsystem.savehalla.ui")
            }
        }
        verify {
            rule {
                minBound(80)
            }
        }
    }
}
