plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

// ZIP support uses java.util.zip from the JDK/Android runtime: no third-party dependency.
dependencies {
    api(project(":storage:api"))
    testImplementation(libs.junit)
    testImplementation(project(":storage:local"))
}
