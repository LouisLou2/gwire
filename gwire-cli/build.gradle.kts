plugins {
    id("gwire.kotlin-jvm")
    application
}

version = "0.1.0"

application {
    mainClass.set("dev.gwire.cli.MainKt")
    applicationName = "gwire"
}

tasks.named<Tar>("distTar") {
    compression = Compression.GZIP
    archiveExtension.set("tar.gz")
}

dependencies {
    implementation(project(":gwire-core"))
    implementation(project(":gwire-mcp"))
    implementation(project(":gwire-server"))
    implementation(libs.clikt)
    implementation(libs.mordant)
    runtimeOnly(libs.slf4j.nop)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation(kotlin("test"))
}
