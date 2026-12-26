import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val sharedDebugKeystoreFile = System.getenv("OMADO_DEBUG_KEYSTORE_PATH")
    ?.takeIf { it.isNotBlank() }
    ?.let { file(it) }
    ?: file("${System.getProperty("user.home")}/.android/omado-shared-debug.keystore")

val releaseKeystoreBase64 = System.getenv("OMADO_RELEASE_KEYSTORE_BASE64")?.takeIf { it.isNotBlank() }
val releaseKeystorePath = System.getenv("OMADO_RELEASE_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val releaseStorePassword = System.getenv("OMADO_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
val releaseKeyAlias = System.getenv("OMADO_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val releaseKeyPassword = System.getenv("OMADO_KEY_PASSWORD")?.takeIf { it.isNotBlank() }

val resolvedReleaseKeystoreFile = when {
    releaseKeystoreBase64 != null -> {
        val target = layout.buildDirectory.file("signing/omado-release.jks").get().asFile
        target.parentFile.mkdirs()
        target.writeBytes(Base64.getMimeDecoder().decode(releaseKeystoreBase64))
        target
    }
    releaseKeystorePath != null -> file(releaseKeystorePath)
    else -> null
}

val hasReleaseSigning = resolvedReleaseKeystoreFile != null &&
    resolvedReleaseKeystoreFile.exists() &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

android {
    namespace = "ar.com.houseofnd.omado.wear"
    compileSdk = 36

    defaultConfig {
        // Must match omado-android exactly for Wearable Data Layer API routing.
        applicationId = "ar.com.houseofnd.omado"
        minSdk = 30
        targetSdk = 35
        // Prefix 20 differentiates Wear OS APKs from Android phone/tablet APKs (prefix 10).
        versionCode = 20030000
        versionName = "3.0.0"
    }

    signingConfigs {
        if (sharedDebugKeystoreFile.exists()) {
            named("debug") {
                storeFile = sharedDebugKeystoreFile
                storePassword = System.getenv("OMADO_DEBUG_KEYSTORE_PASSWORD") ?: "android"
                keyAlias = System.getenv("OMADO_DEBUG_KEY_ALIAS") ?: "androiddebugkey"
                keyPassword = System.getenv("OMADO_DEBUG_KEY_PASSWORD") ?: "android"
            }
        } else {
            logger.warn(
                "omado-shared-debug.keystore not found at ${sharedDebugKeystoreFile.absolutePath}; " +
                    "falling back to default debug keystore. Data Layer requires matching SHA-256 " +
                    "certificates with omado-android."
            )
        }

        if (hasReleaseSigning) {
            create("release") {
                storeFile = resolvedReleaseKeystoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.wear.phone.interactions)
    implementation(libs.google.play.services.wearable)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.androidx.room.testing)
}
