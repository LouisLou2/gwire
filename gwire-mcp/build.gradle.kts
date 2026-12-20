plugins {
    id("gwire.kotlin-jvm")
}

dependencies {
    implementation(project(":gwire-core"))
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.slf4j.nop)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
