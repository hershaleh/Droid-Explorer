plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "com.droidexplorer.feature.files"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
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
    implementation(project(":ui:design"))
    implementation(project(":core:capabilities"))
    implementation(project(":storage:api"))
    api(project(":feature:tools"))
    implementation(libs.mlkit.text)
    implementation(libs.tesseract)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(project(":storage:local"))
    implementation(project(":storage:archive"))
    implementation(project(":storage:network"))
    // SVG drawing: AndroidSVG (Apache License 2.0).
    implementation(libs.androidsvg)
    // PDF text for searching inside PDFs: PdfBox-Android (Apache License 2.0).
    // Its own BouncyCastle copy clashes with the one SMB brings; PDF files with a certificate lock are not supported anyway.
    implementation(libs.pdfbox.android) { exclude(group = "org.bouncycastle") }
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work)
    testImplementation(libs.androidx.work.testing)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
