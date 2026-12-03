import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.aboutlibraries)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "org.njarasoa.fijerena"
    compileSdk = 37

    // Only the app's languages (English, French, Malagasy): the libraries bring their own texts in
    // about 100 languages, which the app never shows.
    androidResources {
        localeFilters += listOf("en", "fr", "mg")
    }

    defaultConfig {
        // Its own id, so the phone APK never replaces the TV app on a device (public release plan, D2).
        applicationId = "org.njarasoa.fijerena.mobile"
        minSdk = 28
        targetSdk = 35
        // Both apps' version, in gradle.properties: a release tag must match it (release.yml).
        versionCode = providers.gradleProperty("fijerena.versionCode").get().toInt()
        versionName = providers.gradleProperty("fijerena.versionName").get()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        val gitHash =
            try {
                providers
                    .exec {
                        commandLine("git", "rev-parse", "--short", "HEAD")
                    }.standardOutput.asText
                    .get()
                    .trim()
            } catch (e: Exception) {
                "unknown"
            }

        // The commit's own date, in UTC, for About: the same on every machine that builds it.
        val commitTime =
            try {
                providers
                    .exec {
                        environment("TZ", "UTC")
                        commandLine("git", "log", "-1", "--format=%cd", "--date=format-local:%Y-%m-%d %H:%M UTC")
                    }.standardOutput.asText
                    .get()
                    .trim()
            } catch (e: Exception) {
                "unknown"
            }

        val buildTime = SimpleDateFormat("yyyy-MM-dd HH:mm z", Locale.US).format(Date())
        buildConfigField("String", "GIT_HASH", "\"$gitHash\"")
        buildConfigField("String", "COMMIT_TIME", "\"$commitTime\"")
        buildConfigField("String", "BUILD_TIME", "\"$buildTime\"")
    }

    // Release signing (release plan D7): the key from FIJERENA_* environment variables in CI, or from
    // keystore.properties (never committed) on a developer's machine. Without either, a release
    // build is unsigned.
    signingConfigs {
        val keystoreProperties =
            rootProject.file("keystore.properties").takeIf { it.exists() }?.let { file ->
                Properties().apply { file.inputStream().use { load(it) } }
            }

        fun signingValue(
            env: String,
            key: String,
        ): String? = providers.environmentVariable(env).orNull ?: keystoreProperties?.getProperty(key)
        signingValue("FIJERENA_KEYSTORE_FILE", "storeFile")?.let { path ->
            create("release") {
                storeFile = rootProject.file(path)
                storePassword = signingValue("FIJERENA_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signingValue("FIJERENA_KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("FIJERENA_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        // Each build type names itself in the manifest (meta-data fijerena.buildType): Live Sync
        // shows it in the device list (device builds plan). localRelease sets its own after initWith.
        debug {
            manifestPlaceholders["fijerenaBuildType"] = "debug"
            // Emulators are x86/x86_64; without these the debug build ran its ARM libraries
            // under binary translation there. Release stays ARM-only (every real device).
            ndk {
                abiFilters += listOf("x86", "x86_64")
            }
        }
        release {
            manifestPlaceholders["fijerenaBuildType"] = "release"
            signingConfig = signingConfigs.findByName("release")
            // R8 shrinks and optimises the code, names kept (proguard-rules.pro). localRelease
            // inherits it (initWith).
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        // The release code, not debuggable, signed with the debug key: it installs over a debug
        // build and keeps the app's data. Only for measuring on our own devices and emulators
        // (scripts/deploy-*.sh --release); never published. Profileable from the shell, so
        // Perfetto still works (src/localRelease/AndroidManifest.xml).
        create("localRelease") {
            initWith(getByName("release"))
            manifestPlaceholders["fijerenaBuildType"] = "localRelease"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            ndk {
                abiFilters += listOf("x86", "x86_64")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    testOptions {
        unitTests {
            // Robolectric Compose tests read the app's resources (strings, themes).
            isIncludeAndroidResources = true
        }
    }
    lint {
        baseline = file("lint-baseline.xml")
        disable.add("UnsafeOptInUsageError")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += setOf("META-INF/INDEX.LIST", "META-INF/DEPENDENCIES")
        }
        jniLibs {
            keepDebugSymbols +=
                setOf(
                    "**/libandroidx.graphics.path.so",
                    "**/libffmpegJNI.so",
                    "**/libsqlite3x.so",
                )
        }
    }
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:player"))
    implementation(project(":core:navigation"))
    implementation(project(":core:network"))
    implementation(libs.libmpv.poc) // mpv test screen only (docs/plans/20261202_mpv-engine-plan.md)

    // Installs the baseline profile on a side-loaded APK too (the baseline profile plan).
    implementation(libs.androidx.profileinstaller)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-extended")

    // coil-compose pulls in org.jetbrains.compose.* (Compose Multiplatform), which ships its own
    // androidx.compose.foundation.layout classes (for example FlowRow) from an older Compose than
    // this app's BOM. The duplicate can win at dex time and cause NoSuchMethodError at runtime.
    // Exclude it: this app is Android-only and gets foundation-layout from the BOM.
    implementation(libs.coil.compose) {
        exclude(group = "org.jetbrains.compose.foundation")
        exclude(group = "org.jetbrains.compose.animation")
        exclude(group = "org.jetbrains.compose.ui")
        exclude(group = "org.jetbrains.compose.runtime")
        exclude(group = "org.jetbrains.compose.material3")
        exclude(group = "org.jetbrains.compose.material")
        exclude(group = "org.jetbrains.compose.components")
    }

    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(libs.kotlinx.coroutines.android)

    // Scanning live sync pairing codes: zxing decodes the CameraX frames
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    // camera-view needs camera-video, which needs media3 (for recording, which we never do). Its
    // newer media3 would lift core:player's media3 to that release, which crashes playback
    // (AbstractMethodError in LoadControl): media3 comes only from core:player.
    implementation(libs.androidx.camera.view) {
        exclude(group = "androidx.media3")
    }

    testImplementation(libs.junit)
    // Compose UI tests on the JVM (Robolectric), no device: connectedAndroidTest uninstalls the
    // app and wipes the device's data (the codebase robustness plan, Phase 5).
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.junit)
    // The Settings tests put an in-memory guide index in place of the native one.
    testImplementation(libs.room.runtime)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

// The baseline profile comes from the emulators, by hand (scripts/generate-baseline-profiles.sh), and
// is committed in src/main/generated/baselineProfiles, which release and localRelease both use: a
// build never needs a device. Only localRelease generates it: that build installs over a debug
// build and keeps the app's data (the journeys need a source and a profile). The release build has
// the release key, which cannot install over a debug build.
baselineProfile {
    automaticGenerationDuringBuild = false
    mergeIntoMain = true
    variants {
        create("localRelease") {
            from(project(":mobile:baselineprofile"))
        }
    }
    warnings {
        // The release variant has no producer on purpose (see above).
        variantHasNoBaselineProfileDependency = false
    }
}

// Settings → About → Open-source licences: every library this app ships, from its dependencies at
// build time, plus the bundled fonts (config/aboutlibraries).
aboutLibraries {
    // No network at build time: licence texts come from config/aboutlibraries/licenses.
    offlineMode = true
    collect {
        configPath = file("../config/aboutlibraries")
    }
}
