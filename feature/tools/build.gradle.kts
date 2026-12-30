plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

// Plain Kotlin logic of the file manager (no Android, no screens): small tools that are tested on the JVM, fast.
dependencies {
    api(project(":storage:api"))
    implementation(project(":storage:archive"))
    testImplementation(libs.junit)
}
