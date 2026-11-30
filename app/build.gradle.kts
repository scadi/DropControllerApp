import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Release signing data: keystore.properties in the repo root (ignored by git) or DROP_* environment variables.
// Without any of them the release APK stays unsigned.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
}

fun signingValue(propertyName: String, envName: String): String? =
    keystoreProperties.getProperty(propertyName)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envName)?.takeIf { it.isNotBlank() }

val releaseStoreFile = signingValue("storeFile", "DROP_KEYSTORE_FILE")
val releaseStorePassword = signingValue("storePassword", "DROP_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "DROP_KEY_ALIAS")
val releaseKeyPassword = signingValue("keyPassword", "DROP_KEY_PASSWORD")
val hasReleaseSigning = releaseStoreFile != null && releaseStorePassword != null &&
        releaseKeyAlias != null && releaseKeyPassword != null

// Single source of the app version: change only this line. versionCode is derived (major * 10000 + minor * 100 + patch)
val appVersionName = "0.9.1"
val appVersionCode = appVersionName.split(".").map { it.toInt() }.let { (major, minor, patch) ->
    major * 10000 + minor * 100 + patch
}

android {
    namespace = "com.example.dropcontroller"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.scadi.dropcontrollerv3"
        minSdk = 24
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

// APK file name: dropController-V3-<version>.apk (release), dropController-V3-<version>-unsigned.apk (release without
// signing data) or dropController-V3-<version>-<build type>.apk (other build types).
// Uses the stable Variant API (AGP 9.x); the old applicationVariants API is deprecated.
androidComponents {
    onVariants { variant ->
        val suffix = when {
            variant.buildType != "release" -> "-${variant.buildType}"
            hasReleaseSigning -> ""
            else -> "-unsigned"
        }
        variant.outputs.forEach { output ->
            output.outputFileName.set("dropController-V3-$appVersionName$suffix.apk")
        }
    }
}

// Warn only when a release APK is really built (not on every debug build or sync)
if (!hasReleaseSigning) {
    gradle.taskGraph.whenReady {
        if (allTasks.any { it.path == ":app:packageRelease" }) {
            logger.warn("Release signing is not configured (keystore.properties / DROP_* variables): " +
                    "the release APK will be unsigned.")
        }
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}