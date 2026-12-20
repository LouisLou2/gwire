import java.io.File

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

val uiDir = rootProject.layout.projectDirectory.dir("gwire-ui")
val uiDistDir = layout.buildDirectory.dir("ui-dist")
val miseShimsDir = File(System.getProperty("user.home"), ".local/share/mise/shims")

fun resolvePnpmExecutable(shimsDir: File): String {
    val pathEnv = System.getenv("PATH").orEmpty()
    for (dir in pathEnv.split(File.pathSeparatorChar)) {
        if (dir.isBlank()) continue
        val candidate = File(dir, "pnpm")
        if (candidate.isFile && candidate.canExecute()) return candidate.absolutePath
    }
    val shimCandidate = File(shimsDir, "pnpm")
    if (shimCandidate.isFile && shimCandidate.canExecute()) return shimCandidate.absolutePath
    return "pnpm"
}

val pnpmBin = resolvePnpmExecutable(miseShimsDir)
val effectiveUiPath = buildString {
    if (miseShimsDir.isDirectory) {
        append(miseShimsDir.absolutePath).append(File.pathSeparatorChar)
    }
    append(System.getenv("PATH").orEmpty())
}

val installUiDeps = tasks.register<Exec>("installUiDeps") {
    description = ""
    workingDir = uiDir.asFile
    environment("PATH", effectiveUiPath)
    inputs.file(uiDir.file("package.json"))
    inputs.file(uiDir.file("pnpm-lock.yaml"))
    inputs.file(uiDir.file("pnpm-workspace.yaml"))
    outputs.file(uiDir.file("node_modules/.modules.yaml"))
    commandLine(pnpmBin, "install", "--frozen-lockfile")
}

val buildUi = tasks.register<Exec>("buildUi") {
    description = ""
    dependsOn(installUiDeps)
    workingDir = uiDir.asFile
    environment("PATH", effectiveUiPath)
    inputs.file(uiDir.file("package.json"))
    inputs.file(uiDir.file("pnpm-lock.yaml"))
    inputs.file(uiDir.file("pnpm-workspace.yaml"))
    inputs.file(uiDir.file("index.html"))
    inputs.file(uiDir.file("tsconfig.json"))
    inputs.file(uiDir.file("vite.config.ts"))
    inputs.dir(uiDir.dir("src"))
    outputs.dir(uiDistDir)
    commandLine(
        pnpmBin,
        "exec",
        "vite",
        "build",
        "--outDir",
        uiDistDir.get().asFile.absolutePath,
        "--emptyOutDir"
    )
}

tasks.named<ProcessResources>("processResources") {
    from(buildUi) {
        into("ui")
    }
}
