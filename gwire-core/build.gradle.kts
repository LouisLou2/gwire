plugins {
    id("gwire.kotlin-jvm")
}

dependencies {
    api(libs.kotlinx.serialization.json)
    implementation("org.gradle:gradle-tooling-api:8.14.3")
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.slf4j.nop)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
