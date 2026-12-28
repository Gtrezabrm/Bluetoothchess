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
        // CI bumps this on every run so each new APK installs over the previous one.
        val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = run
        versionName = "1.0.$run"
        resourceConfigurations += listOf("en", "fa")
    }

    // One fixed key for debug AND release builds, so every build updates the installed app.
    // The private key comes from the environment (CI secrets); without it (forks, local builds)
    // the old, public development key in the repository is used.
    signingConfigs {
        create("shared") {
            val privateStore = System.getenv("KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
            val password = if (privateStore != null) System.getenv("KEYSTORE_PASSWORD") else "btchess123"
            storeFile = privateStore?.let { file(it) } ?: file("btchess.jks")
            storePassword = password
            keyAlias = "btchess"
            keyPassword = password
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("shared")
        }
        release {
            signingConfig = signingConfigs.getByName("shared")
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
    lint {
        textReport = true
        abortOnError = false
    }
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
