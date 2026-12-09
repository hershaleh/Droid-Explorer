plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

// FTP uses Apache Commons Net, SMB uses smbj, WebDAV uses OkHttp (all Apache License 2.0).
dependencies {
    implementation(project(":core:capabilities"))
    api(project(":storage:api"))
    implementation(libs.commons.net)
    implementation(libs.smbj)
    implementation(libs.okhttp)
    testImplementation(libs.junit)
    testImplementation(libs.mockftpserver)
    testImplementation(project(":storage:local"))
    testImplementation(libs.slf4j.nop)
}
