plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

// ZIP uses java.util.zip. TAR (+gz, bz2, xz) and 7z use Apache Commons Compress and XZ for Java (Apache 2.0 / public domain).
// RAR is left out on purpose: its license does not allow building a compressor and limits free reuse.
dependencies {
    api(project(":storage:api"))
    implementation(libs.commons.compress)
    implementation(libs.xz)
    // Password-protected ZIP (AES-256), reading and writing (Apache 2.0).
    implementation(libs.zip4j)
    // RAR, reading only (extraction code under the UnRAR licence: it may not be used to make RAR files).
    implementation(libs.junrar)
    testImplementation(libs.junit)
    testImplementation(project(":storage:local"))
}
