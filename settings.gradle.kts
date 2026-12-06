pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/")
        maven("https://maven.kikugie.dev/releases") { name = "KikuGie Releases" }
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.10"
    // picks the right Loom variant: remapping for obfuscated 1.21.x, plain for 26.1+
    id("dev.kikugie.loom-back-compat") version "0.4.3"
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

stonecutter {
    create(rootProject) {
        // 1.21.11 is the source of truth: the code in src/ is written for it
        versions("1.21.11", "26.2", "26.3") // 1.21.10 : pas encore porté (voir stonecutter.properties.toml)
        vcsVersion = "1.21.11"
    }
}

// Project name (jar = ParanoiaMod-<version>+<mc>.jar)
rootProject.name = "ParanoiaMod"
