import org.gradle.api.GradleException

plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

kotlin {
    jvmToolchain(21)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

val checkSourceHygiene = tasks.register("checkSourceHygiene") {
    group = "verification"
    description = "Enforces max 400 lines per production Kotlin file and max 10 files per directory."
    val mainKotlinDir = layout.projectDirectory.dir("src/main/kotlin").asFile
    val projectPath = project.path
    inputs.dir(mainKotlinDir).optional()

    doLast {
        if (!mainKotlinDir.exists()) return@doLast
        val violations = mutableListOf<String>()

        mainKotlinDir.walkTopDown().filter { it.isDirectory }.forEach { dir ->
            val children = dir.listFiles()?.filter { it.isFile && it.extension == "kt" }.orEmpty()
            if (children.size > 10) {
                val relDir = dir.relativeTo(mainKotlinDir).path.ifEmpty { "<root>" }
                violations += "$projectPath directory '$relDir' has ${children.size} .kt files (max 10)"
            }
            children.forEach { file ->
                val lineCount = file.readLines().size
                if (lineCount > 400) {
                    val relFile = file.relativeTo(mainKotlinDir).path
                    violations += "$projectPath file '$relFile' has $lineCount lines (max 400)"
                }
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "Source hygiene violations in $projectPath:\n" + violations.joinToString("\n") { "  - $it" }
            )
        }
    }
}

tasks.named("check") {
    dependsOn(checkSourceHygiene)
}
