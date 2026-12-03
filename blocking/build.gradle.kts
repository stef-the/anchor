plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.stefthe.anchor.blocking"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    buildTypes { debug { enableUnitTestCoverage = true } }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core"))
    api(project(":partner-lock"))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
