plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.ahmed.zad"
    compileSdk = 35

    // Instrumented tests normally run against the debug build. Pass
    // -PzadTestBuildType=release to run the same device tests against the
    // R8-minified release build, which is where a missing keep rule shows up.
    testBuildType = (project.findProperty("zadTestBuildType") as String?) ?: "debug"

    signingConfigs {
        if (System.getenv("ZAD_KEYSTORE_FILE") != null) {
            create("zadRelease") {
                storeFile = file(System.getenv("ZAD_KEYSTORE_FILE"))
                storeType = "PKCS12"
                storePassword = file(System.getenv("ZAD_STOREPASS_FILE")).readText()
                keyPassword = storePassword
                keyAlias = "zadrelease"
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
        named("debug") {
            enableV1Signing = true
            enableV3Signing = true
        }
    }

    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        applicationId = "dev.ahmeddawood.zadfinance"
        minSdk = 26
        targetSdk = 35
        versionCode = 22
        versionName = "2.0.10"
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (System.getenv("ZAD_KEYSTORE_FILE") != null) "zadRelease" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            // Used only when the device-test APK is minified alongside this build
            // (-PzadTestBuildType=release).
            testProguardFiles("proguard-test-rules.pro")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    testOptions { unitTests.isIncludeAndroidResources = true }

    sourceSets {
        // The exported Room schemas are read by MigrationTestHelper from assets.
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    buildFeatures {
        compose = true
    }
}

ksp {
    // Write the Room schema JSON into the repository so migrations can be tested.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.room:room-testing:2.6.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.robolectric:robolectric:4.14.1")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    // androidx.test:runner (used by the release device tests) calls
    // androidx.tracing.Trace in onCreate. The minified device-test APK takes its
    // mapping from the app, so the class has to live in the app or the test
    // process dies before running a single test.
    implementation("androidx.tracing:tracing:1.2.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
}
