import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val signingProps = Properties()
val signingPropsFile = File(System.getProperty("user.home"), "Library/Application Support/OldSchool/signing/signing.properties")
if (signingPropsFile.exists()) signingPropsFile.inputStream().use { signingProps.load(it) }

fun signingSetting(key: String, env: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: signingProps.getProperty(key)?.takeIf { it.isNotBlank() }

val sharedStoreFile = signingSetting("storeFile", "OLDSCHOOL_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
val sharedStorePass = signingSetting("storePassword", "OLDSCHOOL_STORE_PASSWORD")
val sharedKeyAlias = signingSetting("keyAlias", "OLDSCHOOL_KEY_ALIAS")
val sharedKeyPass = signingSetting("keyPassword", "OLDSCHOOL_KEY_PASSWORD")
val hasSharedSigning = sharedStoreFile != null && sharedStorePass != null && sharedKeyAlias != null && sharedKeyPass != null

android {
    namespace = "com.oldschool.player"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.oldschool.player"
        minSdk = 26
        targetSdk = 35
        versionCode = 14
        versionName = "0.9.5"
    }

    signingConfigs {
        create("shared") {
            if (hasSharedSigning) {
                storeFile = sharedStoreFile
                storePassword = sharedStorePass
                keyAlias = sharedKeyAlias
                keyPassword = sharedKeyPass
            }
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName(if (hasSharedSigning) "shared" else "debug")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (hasSharedSigning) "shared" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":engine"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.media)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    testImplementation(libs.junit)
}
