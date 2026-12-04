import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// One version for both apps: ../version.properties (read as UTF-8 for the treat name).
val versionProps = Properties().apply {
    rootProject.file("../version.properties").reader(Charsets.UTF_8).use { load(it) }
}
val appVersion: String = versionProps.getProperty("version")
val appCodename: String = versionProps.getProperty("codename")
val versionParts = appVersion.split(".").map { it.toInt() }
// Java string literal with \uXXXX escapes, so the Cyrillic name survives any build encoding
val codenameLiteral = appCodename.map { if (it.code < 128) it.toString() else "\\u%04x".format(it.code) }.joinToString("")

android {
    namespace = "com.micbridge.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.micbridge.app"
        minSdk = 29
        targetSdk = 35
        versionCode = versionParts[0] * 10000 + versionParts[1] * 100 + versionParts[2]
        versionName = appVersion
        buildConfigField("String", "CODENAME", "\"$codenameLiteral\"")
    }

    // One shared key for local and CI builds, so a new APK installs over the old one.
    // Replace it with your own key before publishing anywhere.
    signingConfigs {
        create("shared") {
            storeFile = file("micbridge-dev.jks")
            storePassword = "micbridge"
            keyAlias = "micbridge"
            keyPassword = "micbridge"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("shared")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("shared")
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
        buildConfig = true
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // QR scanner for pairing with the PC (works without Google services)
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
