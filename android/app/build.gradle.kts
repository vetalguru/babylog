plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kover)
}

android {
    namespace = "org.vetalguru.babylog"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "org.vetalguru.babylog"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = rootProject.extra["appVersionCode"] as Int
        versionName = rootProject.extra["appVersion"] as String
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The key comes from the environment (GitHub secrets), never from the
    // repository. Without it the release build stays unsigned.
    val keystore = providers.environmentVariable("BABYLOG_KEYSTORE_PATH").orNull
    signingConfigs {
        if (!keystore.isNullOrEmpty()) {
            create("release") {
                storeFile = file(keystore)
                storePassword = providers.environmentVariable("BABYLOG_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("BABYLOG_KEY_ALIAS").get()
                keyPassword = storePassword
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The WHO growth tables (third_party/who-growth, under the WHO's own licence) ship as assets.
    sourceSets["main"].assets.srcDir(rootProject.file("../third_party"))

    // Bouncy Castle, which SMB brings, has these twice.
    packaging.resources.excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"

    testOptions { unitTests.isIncludeAndroidResources = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

// babylog-<version>-<build type>.apk
base.archivesName.set("babylog-${rootProject.extra["appVersion"]}")

dependencies {
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.room.runtime)
    implementation(libs.work.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    // No versions: they are the submodule's.
    implementation("org.vetalguru.offlinesync:core")
    implementation("org.vetalguru.offlinesync:webdav")
    implementation("org.vetalguru.offlinesync:smb")

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.work.testing)
    testImplementation(libs.compose.ui.test.junit4)
    // The empty activity that Compose UI tests host their content in.
    debugImplementation(libs.compose.ui.test.manifest)

    // Instrumented tests on emulators (CI job "E2E"), against a real server.
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.kotlin.test)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

// Test levels (CI runs each in its own job): -PtestLevel=unit runs the
// tests of plain logic, without Android, a database or a network;
// -PtestLevel=integration runs the rest (Room, HTTP against a fake server,
// WorkManager, Compose UI on Robolectric). Without it, all of them run.
val unitTests = listOf(
    "org.vetalguru.babylog.AppInfoTest",
    "org.vetalguru.babylog.model.*",
    "org.vetalguru.babylog.net.ServerUrlTest",
    "org.vetalguru.babylog.ui.ThemeTest",
    "org.vetalguru.babylog.contacts.ContactLinksTest",
    "org.vetalguru.babylog.record.DayTest",
    "org.vetalguru.babylog.photos.PhotoSizingTest",
    "org.vetalguru.babylog.ui.GrowthTextTest",
    "org.vetalguru.babylog.record.GrowthTest",
    "org.vetalguru.babylog.record.BreastSideTest",
)
val testLevel = providers.gradleProperty("testLevel").orNull

// Coverage of the host tests: koverLogDebug prints it, koverVerifyDebug
// fails under minLineCoverage (per cent of lines), koverHtmlReportDebug and
// koverXmlReportDebug write the reports.
val minLineCoverage = 78

kover {
    reports {
        filters {
            excludes {
                androidGeneratedClasses()
                // Room's generated code and Compose's generated singletons.
                classes("*_Impl", "*_Impl\$*", "*ComposableSingletons*")
            }
        }
        variant("debug") {
            verify {
                rule("Line coverage of the host tests") {
                    minBound(minLineCoverage)
                }
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    when (testLevel) {
        null -> Unit
        "unit" -> filter { unitTests.forEach { includeTestsMatching(it) } }
        "integration" -> filter { unitTests.forEach { excludeTestsMatching(it) } }
        else -> throw GradleException("testLevel must be unit or integration, got '$testLevel'")
    }
    // The test of years of records holds a big copy in memory.
    maxHeapSize = "2g"
    // Robolectric downloads its Android jars at test time; take them from
    // Google's mirror of Maven Central too (see settings.gradle.kts: 429s).
    systemProperty("robolectric.dependency.repo.id", "MavenCentralMirror")
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/")
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        events("failed")
    }
}
