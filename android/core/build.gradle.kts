plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kover)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    api(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt.yml"))
}

// Tests against a real RomM 5.5.2; scripts/check-android.sh integration starts one and runs them.
testing {
    suites {
        register<JvmTestSuite>("integrationTest") {
            useJUnit(libs.versions.junit)
            dependencies {
                implementation(project())
                implementation(libs.kotlin.test.junit)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.okhttp)
            }
            targets.all {
                testTask.configure {
                    // The server is new on every run, so a result from an earlier one says nothing.
                    outputs.upToDateWhen { false }
                }
            }
        }
    }
}

// Only the integration job (-Psavehalla.integration) measures the integration tests; elsewhere the
// coverage reports leave them out, so they never run without their server.
if (!providers.gradleProperty("savehalla.integration").isPresent) {
    kover {
        currentProject {
            instrumentation {
                disabledForTestTasks.add("integrationTest")
            }
        }
    }
}
