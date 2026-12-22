plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.kover) apply false
}

// The one version of the repository: ../VERSION (SemVer).
val appVersion: String = rootDir.parentFile.resolve("VERSION").readText().trim()
require(Regex("""\d+\.\d+\.\d+""").matches(appVersion)) { "VERSION must be X.Y.Z, got '$appVersion'" }
extra["appVersion"] = appVersion

// versionCode from the version: MAJOR*10000 + MINOR*100 + PATCH (0.1.0 -> 100).
val (major, minor, patch) = appVersion.split(".").map { it.toInt() }
require(minor < 100 && patch < 100) { "MINOR and PATCH must stay below 100" }
extra["appVersionCode"] = major * 10000 + minor * 100 + patch
