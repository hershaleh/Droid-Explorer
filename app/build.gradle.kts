plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.droidexplorer.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.droidexplorer"
        minSdk = 26
        targetSdk = 35
        // CI passes the run number as versionCode so every build is newer than the last one (needed for updates).
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "0.0.1"
    }

    // A fixed debug key (not a secret) so every CI build is signed identically and installs as an update.
    // Release builds will use a private key kept in GitHub secrets, never in the repository.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            // On the main branch CI provides the private key through environment variables (decoded from GitHub secrets).
            val privateKey = System.getenv("DX_KEYSTORE_FILE")
            if (!privateKey.isNullOrEmpty() && file(privateKey).isFile) {
                storeFile = file(privateKey)
                storePassword = System.getenv("DX_STORE_PASSWORD")
                keyAlias = System.getenv("DX_KEY_ALIAS")
                keyPassword = System.getenv("DX_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core:capabilities"))
    implementation(project(":ui:design"))
    implementation(project(":feature:files"))
    implementation(project(":storage:api"))
    implementation(project(":storage:local"))
    implementation(project(":storage:archive"))
    implementation(project(":storage:network"))
    implementation(libs.androidx.activity.compose)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
