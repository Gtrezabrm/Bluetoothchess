plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseStoreFile = providers.gradleProperty("BTCHESS_STORE_FILE").orNull
    ?: System.getenv("BTCHESS_STORE_FILE")
val releaseStorePassword = providers.gradleProperty("BTCHESS_STORE_PASSWORD").orNull
    ?: System.getenv("BTCHESS_STORE_PASSWORD")
val releaseKeyAlias = providers.gradleProperty("BTCHESS_KEY_ALIAS").orNull
    ?: System.getenv("BTCHESS_KEY_ALIAS")
val releaseKeyPassword = providers.gradleProperty("BTCHESS_KEY_PASSWORD").orNull
    ?: System.getenv("BTCHESS_KEY_PASSWORD")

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

    // Never commit signing material. Debug builds use Android's generated debug key.
    // Release signing is enabled only when all four values are supplied securely.
    signingConfigs {
        if (listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
                .all { !it.isNullOrBlank() }
        ) {
            create("release") {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            signingConfig = signingConfigs.findByName("release")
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

    testImplementation("junit:junit:4.13.2")
}
