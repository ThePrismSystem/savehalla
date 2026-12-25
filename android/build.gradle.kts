buildscript {
    // The build tools (the Android Gradle plugin, ktlint) ask for versions of these libraries that have
    // published advisories. Each request is moved to a fixed version before Gradle resolves it, so the
    // old one is never downloaded. None of them ships in the APK.
    val patchedLibraries =
        listOf(
            "ch.qos.logback:logback-classic:1.6.10",
            "ch.qos.logback:logback-core:1.6.10",
            "com.google.guava:guava:33.8.0-jre",
            "org.apache.commons:commons-lang3:3.22.0",
            "org.apache.httpcomponents:httpclient:4.5.14",
            "org.bitbucket.b_c:jose4j:0.9.7",
            "org.bouncycastle:bcpkix-jdk18on:1.87",
            "org.bouncycastle:bcprov-jdk18on:1.87",
            "org.bouncycastle:bcutil-jdk18on:1.87",
            "org.freemarker:freemarker:2.3.35",
            "org.jdom:jdom2:2.0.6.1",
        ).associate { it.substringBeforeLast(':') to it.substringAfterLast(':') }
    extra["patchedLibraries"] = patchedLibraries
    configurations.classpath {
        resolutionStrategy.eachDependency {
            patchedLibraries["${requested.group}:${requested.name}"]?.let { useVersion(it) }
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.kover) apply false
}

val patchedLibraries = extra["patchedLibraries"] as Map<*, *>

allprojects {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            (patchedLibraries["${requested.group}:${requested.name}"] as String?)?.let { useVersion(it) }
        }
    }
}
