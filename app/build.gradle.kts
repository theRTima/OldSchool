plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.oldschool.player"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.oldschool.player"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "0.9.1"
    }

    signingConfigs {
        create("shared") {
            storeFile = rootProject.file("keystore/debug.jks")
            storePassword = "oldschool"
            keyAlias = "oldschool"
            keyPassword = "oldschool"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("shared")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("shared")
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
