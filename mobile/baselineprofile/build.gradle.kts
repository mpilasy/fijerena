// The mobile app's baseline profile producer (docs/plans/20261129_baseline-profile-plan.md): Macrobenchmark
// journeys that run on an emulator. scripts/generate-baseline-profiles.sh runs them; a build of the
// app never does.
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "org.njarasoa.fijerena.mobile.baselineprofile"
    compileSdk = 37

    defaultConfig {
        minSdk = 30
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The app's localRelease build type: the plugin makes nonMinifiedLocalRelease from it, which the
    // journeys run on (the app's build.gradle.kts says why).
    buildTypes {
        create("localRelease")
    }

    targetProjectPath = ":mobile"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

// The emulator that is connected (ANDROID_SERIAL), not a Gradle managed device.
baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.junit)
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.uiautomator)
}
