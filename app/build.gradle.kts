plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.acwindows"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.acwindows"
        minSdk = 26          // Android 8.0; covers ~99% of active devices
        targetSdk = 34
        versionCode = 1
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        // Debug builds are signed with the auto-generated debug key, which is all
        // you need to sideload to your own phone over USB.
        release {
            isMinifyEnabled = false
        }
        // Invented weather behind a scene switch, installed beside the real app: see SampleActivity.
        create("sample") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".sample"
            matchingFallbacks += "debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
    // Compose compiler 1.5.14 is the matched pair for Kotlin 1.9.24.
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    // Fixtures the JVM and the on-device widget tests both draw from.
    sourceSets {
        getByName("test").java.srcDir("src/sharedTest/java")
        getByName("androidTest").java.srcDir("src/sharedTest/java")
        getByName("sample").java.srcDir("src/sampleData/java")
    }
    // Robolectric needs the merged resources/assets/manifest to inflate layouts and load
    // fonts/drawables — without this the widget render tests see no resources.
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // SceneShots reads these, so a changed look has to run it again.
        unitTests.all { test ->
            listOf("ACW_SHOTS", "ACW_LOOK", "ACW_SCENES").forEach { test.inputs.property(it, System.getenv(it).orEmpty()) }
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // WorkManager drives the periodic background refresh of the widget.
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Jetpack Compose (the launcher app UI). The BOM pins the compose-* versions
    // to one known-good, mutually-compatible set.
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")

    // JVM unit tests: `./gradlew testDebugUnitTest`.
    testImplementation("junit:junit:4.13.2")
    // Robolectric runs the widget bitmap renderers on the JVM with a real (native-graphics)
    // Canvas + resources, so a render that crashes or comes out blank fails `./gradlew test`
    // in seconds, no emulator. It does NOT fully reproduce launcher RemoteViews inflation —
    // that's the instrumented test's job (WidgetInflationTest).
    testImplementation("org.robolectric:robolectric:4.14.1")

    // Instrumented widget test: runs the real RemoteViews.apply() on a device/emulator, the
    // exact inflation the launcher does. `./gradlew connectedDebugAndroidTest`.
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
}
