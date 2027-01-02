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
    implementation(libs.commons.compress)
    // Commons Compress reads LZMA, which most 7z files use, only with this beside it.
    runtimeOnly(libs.xz)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt.yml"))
}

// Tests against a real RomM 5.5.2. scripts/check-android.sh integration starts one and runs them.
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

// The integration tests are tests, so their own lines aren't code to cover.
kover {
    currentProject {
        sources {
            excludedSourceSets.add("integrationTest")
        }
    }
}

// Only the integration job (-Psavehalla.integration) measures the integration tests. Elsewhere the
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

// One jar of the fuzz targets (src/test/kotlin/.../core/fuzz) and everything they run, which
// .clusterfuzzlite/build.sh hands to Jazzer.
tasks.register<Jar>("fuzzJar") {
    archiveClassifier.set("fuzz")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(sourceSets.main.map { it.output }, sourceSets.test.map { it.output })
    from(configurations.runtimeClasspath.map { jars -> jars.map(::zipTree) })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "**/module-info.class")
}
