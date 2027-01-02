import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import javax.inject.Inject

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
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Native libraries stay extracted on the device, where sigil loads them.
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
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
    // argosy-sigil, unmodified (MPL-2.0). scripts/verify-sigil.sh checks its SHA-256.
    implementation(files("libs/sigil-v2.3.0-android.aar"))
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.libsu.core)
    implementation(libs.zxing.core)

    // The core module's coverage counts in this report.
    kover(project(":core"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.intents)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlin.test.junit)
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

/** Tells the unit tests the libraries of the release APK, each of which needs an entry in the licence notices. */
class ShippedModules(
    @get:Input val modules: Provider<Set<String>>,
) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-Dsavehalla.modules=${modules.get().sorted().joinToString(",")}")

    companion object {
        fun below(root: ResolvedComponentResult): Set<String> {
            val seen = linkedSetOf(root)
            val open = ArrayDeque(seen)
            while (open.isNotEmpty()) {
                open
                    .removeFirst()
                    .dependencies
                    .filterIsInstance<ResolvedDependencyResult>()
                    .map { it.selected }
                    .filter(seen::add)
                    .forEach(open::add)
            }
            return seen
                .map { it.id }
                .filterIsInstance<ModuleComponentIdentifier>()
                .map { "${it.group}:${it.module}" }
                .toSet()
        }
    }
}

val shippedModules = objects.setProperty<String>()

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        shippedModules.set(
            variant.runtimeConfiguration.incoming.resolutionResult.rootComponent
                .map(ShippedModules::below),
        )
    }
}

// Some unit tests read the manifest, the network rules and the licences from disk. Run them again when those change.
tasks.withType<Test>().configureEach {
    inputs.file("src/main/AndroidManifest.xml")
    inputs.dir("src/main/res/xml")
    inputs.dir("src/main/assets/licenses")
    inputs.dir("libs")
    jvmArgumentProviders.add(ShippedModules(shippedModules))
}

/** Writes the GameCube disc the device tests play, from the script RomM's test library uses too. */
abstract class TestDisc : DefaultTask() {
    @get:Inject
    abstract val exec: ExecOperations

    @get:InputFile
    abstract val script: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun write() {
        // The end-to-end test copies the first to the device. The sigil tests read the second.
        for (path in listOf("SaveHalla Disc (USA).iso", "sigil/games/SaveHalla Disc (USA).iso")) {
            exec.exec {
                commandLine(
                    script.get().asFile.path,
                    outputDir
                        .file(path)
                        .get()
                        .asFile.path,
                )
            }
        }
    }
}

val testDisc =
    tasks.register<TestDisc>("testDisc") {
        script.set(layout.projectDirectory.file("../../scripts/test-disc.sh"))
        outputDir.set(layout.buildDirectory.dir("generated/testDisc"))
    }

androidComponents {
    onVariants { variant ->
        variant.deviceTests.values.forEach {
            it.sources.assets?.addGeneratedSourceDirectory(
                testDisc,
                TestDisc::outputDir,
            )
        }
    }
}
