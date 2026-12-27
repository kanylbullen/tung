import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Domain logic without Android or the JVM: Kotlin Multiplatform, so the phone,
// the watch, the server, the web app and, later, an iOS app share one
// implementation. The JVM target serves the Android modules and the server,
// the JS target the web app, and the iOS targets are compiled (not linked)
// here so commonMain stays iOS-clean. Nothing in commonMain may import
// android.*, androidx.*, java.* or javax.*; NoJvmImportsTest enforces that.
// What needs the JVM (the locale's collator) lives in jvmMain, and the
// browser's equivalent in jsMain.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    // The iOS app's targets: their klibs compile on any host (no Xcode needed
    // for that), so CI proves commonMain is iOS-clean; linking and running
    // need a Mac.
    iosArm64()
    iosSimulatorArm64()
    // The Apple Watch app's (iosApp/TungWatch, through data's TungWatchCore).
    watchosArm64()
    watchosSimulatorArm64()
    watchosDeviceArm64()

    // The web app's target (web/): the browser's own JavaScript. Only the
    // library is built here (no executable), and its collation is jsMain's
    // Intl.Collator (BrowseJs.kt).
    js {
        browser {
            testTask {
                // commonTest runs here too, in headless Chrome (Karma), as web/'s tests do.
                useKarma { useChromeHeadless() }
            }
        }
    }

    jvm {
        // Bytecode 17, the same target as the app (app/build.gradle.kts), compiled by
        // whatever JDK runs Gradle. jvmToolchain(17) would require a JDK 17 install
        // that neither the dev server nor the build otherwise needs.
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        commonMain.dependencies {
            // Part of the public API: ExtendedExercise is @Serializable, ExtendedCatalog.all() suspends,
            // and dates are kotlinx-datetime's LocalDate and TimeZone.
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
            // 0.7, as Compose Multiplatform's material3 pulls it into the iOS framework: built
            // against 0.6, core's Instant and Clock calls were left unlinked there. Instant
            // and Clock are kotlin.time's since 0.7.
            api("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")
            // End-to-end encryption (docs/e2ee-plan.md): AES-GCM, HKDF, SHA-256 and a
            // platform CSPRNG behind one multiplatform API. 0.5.0 is the last line built
            // with Kotlin 2.2; 0.6.0 needs 2.3.
            implementation("dev.whyoleg.cryptography:cryptography-core:0.5.0")
            implementation("dev.whyoleg.cryptography:cryptography-provider-optimal:0.5.0")
            implementation("dev.whyoleg.cryptography:cryptography-random:0.5.0")
        }
        // The portable tests: kotlin.test, run on the JVM, in the browser (JS) and on the iOS
        // simulator, so a platform difference in commonMain (a regex Kotlin/Native lacks) fails
        // a test before it reaches a phone.
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
        }
        // What needs the JVM (files on disk, the JDK's UUID, MD5 and Normalizer, a Locale's
        // collator, reflection) stays on JUnit 4 here.
        jvmTest.dependencies {
            implementation("junit:junit:4.13.2")
        }
        // kotlinx-datetime's time-zone database in the browser, as web/ loads it (jsTest's
        // TimeZoneDatabase.kt); only the tests need it, core's library leaves it to the app.
        jsTest.dependencies {
            implementation(npm("@js-joda/timezone", "2.3.0"))
        }
    }
}

tasks.named<Test>("jvmTest") {
    // Lets NoJvmImportsTest find the sources regardless of the working directory.
    systemProperty("tung.core.commonSrc", layout.projectDirectory.dir("src/commonMain").asFile.absolutePath)
}

// A multiplatform module has no `test` task of its own; this alias keeps
// `./gradlew test` (and CI) running core's tests as before.
tasks.register("test") {
    group = "verification"
    description = "Runs core's tests (an alias of jvmTest)."
    dependsOn("jvmTest")
}
