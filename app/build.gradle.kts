plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.reelguard"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.reelguard"
        testInstrumentationRunner = "dev.reelguard.StrictTests"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "Strict Mode"
    }
    buildTypes {
        release {
            isDebuggable = false
            isJniDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
        // Performance tests use a different app ID, signing key and a local test target.
        if (providers.gradleProperty("performanceTests").isPresent) {
            create("benchmark") {
                initWith(getByName("release"))
                applicationIdSuffix = ".bench"
                signingConfig = signingConfigs.getByName("debug")
                matchingFallbacks += "release"
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = false }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation("com.google.android.material:material:1.12.0")
    testImplementation("junit:junit:4.13.2")
}
