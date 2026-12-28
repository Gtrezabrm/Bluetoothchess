plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.btchess"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.btchess"
        minSdk = 26
        targetSdk = 35
        // The build number only grows (one CI counter for test and official builds), so a newer APK
        // always installs over an older one. The name comes from appVersion in gradle.properties.
        val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        val appVersion = providers.gradleProperty("appVersion").get()
        versionCode = run
        versionName = if (System.getenv("OFFICIAL_RELEASE") == "true") appVersion else "$appVersion-test.$run"
        resourceConfigurations += listOf("en", "fa")
    }

    // "dev" is the old public key in the repository: debug builds, forks and local builds.
    // "release" is the private key, handed in by CI from the repository secrets (see RELEASING.md).
    signingConfigs {
        create("dev") {
            storeFile = file("btchess.jks")
            storePassword = "btchess123"
            keyAlias = "btchess"
            keyPassword = "btchess123"
        }
        create("release") {
            val privateStore = System.getenv("KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
            // a pasted secret easily picks up a trailing line break
            val password = if (privateStore != null) System.getenv("KEYSTORE_PASSWORD")?.trim() else "btchess123"
            storeFile = privateStore?.let { file(it) } ?: file("btchess.jks")
            storePassword = password
            keyAlias = "btchess"
            keyPassword = password
        }
    }

    buildTypes {
        debug {
            // never the private key: a debuggable build signed with it could replace the real app
            signingConfig = signingConfigs.getByName("dev")
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions {
        unitTests.all { it.testLogging { events("passed", "failed", "skipped") } } // visible in the CI log
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1") // virtual time
}
