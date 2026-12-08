pluginManagement {
    includeBuild("build-logic")
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    @Suppress("UnstableApiUsage") // Gradle still marks centralized repository declarations as incubating.
    repositories {
        mavenCentral()
    }
}

rootProject.name = "kotlin-packages"
include("argparse", "cuid")
