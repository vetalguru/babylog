rootProject.name = "babylog"

// Google's mirror of Maven Central first: parallel CI jobs on a cold cache
// got HTTP 429 (Too Many Requests) from repo.maven.apache.org, which failed
// plugin resolution. Maven Central itself stays as the fallback.
val centralMirror = "https://maven-central.storage-download.googleapis.com/maven2/"

pluginManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    // Downloads the JDK of jvmToolchain() where it is missing (CI, WSL).
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven(centralMirror) { name = "MavenCentralMirror" }
        mavenCentral()
    }
}

// The records and their sync: a git submodule (git submodule update --init).
includeBuild("../offline-sync")
include(":app")
