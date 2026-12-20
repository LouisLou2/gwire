package dev.gwire.core.cache

import dev.gwire.core.collector.GradleDaemonClient
import dev.gwire.core.model.CURRENT_SCHEMA_VERSION
import java.nio.ByteBuffer
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest

/**
 * Pure whitelist file walker and framed SHA-256 fingerprint calculator (Law 7).
 */
internal object BuildInputHasher {
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    private val ALWAYS_PRUNED_DIRS = setOf(
        "build",
        ".gradle",
        ".git",
        ".kotlin",
        ".idea",
        "node_modules",
        "out"
    )

    private val WHITELIST_FILENAMES = setOf(
        "settings.gradle",
        "settings.gradle.kts",
        "build.gradle",
        "build.gradle.kts",
        "gradle.properties"
    )

    private val WHITELIST_RELATIVE_PATHS = setOf(
        "gradle/libs.versions.toml",
        "gradle/wrapper/gradle-wrapper.properties"
    )

    fun computeConfigHash(
        projectDir: Path,
        userHomeDir: Path?,
        extractorVersion: String,
        initScriptBytes: ByteArray,
        requestedTasks: List<String>,
        projectProperties: List<String>
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val whitelistedFiles = collectWhitelistedFiles(projectDir, userHomeDir)

        for ((key, filePath) in whitelistedFiles) {
            val contentBytes = Files.readAllBytes(filePath)
            updateFramed(digest, key.toByteArray(Charsets.UTF_8), contentBytes)
        }

        val initScriptHash = sha256Hex(initScriptBytes)
        updateFramed(digest, "meta:initScriptSha256", initScriptHash)
        updateFramed(digest, "meta:extractorVersion", extractorVersion)
        updateFramed(digest, "meta:schemaVersion", CURRENT_SCHEMA_VERSION.toString())

        val sortedTasks = requestedTasks.sorted()
        updateFramed(digest, "meta:requestedTasksCount", sortedTasks.size.toString())
        for ((index, task) in sortedTasks.withIndex()) {
            updateFramed(digest, "meta:requestedTask:$index", task)
        }

        val sortedProps = GradleDaemonClient.normalizeProjectProperties(projectProperties)
        updateFramed(digest, "meta:projectPropsCount", sortedProps.size.toString())
        for ((index, prop) in sortedProps.withIndex()) {
            updateFramed(digest, "meta:projectProp:$index", prop)
        }

        return digest.digest().toHexString()
    }

    fun collectWhitelistedFiles(projectDir: Path, userHomeDir: Path?): List<Pair<String, Path>> {
        val collected = ArrayList<Pair<String, Path>>()
        if (!Files.isDirectory(projectDir)) {
            return collected
        }

        Files.walkFileTree(projectDir, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (dir == projectDir) {
                    return FileVisitResult.CONTINUE
                }
                val relPath = projectDir.relativize(dir).toString().replace('\\', '/')
                val dirName = dir.fileName.toString()

                if (dirName in ALWAYS_PRUNED_DIRS) {
                    return FileVisitResult.SKIP_SUBTREE
                }
                if (!isUnderBuildLogic(relPath) && dirName == "src") {
                    // NOTE: Law 7 — Never scan src/** outside buildSrc/ and build-logic/.
                    return FileVisitResult.SKIP_SUBTREE
                }
                return FileVisitResult.CONTINUE
            }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (!attrs.isRegularFile) {
                    return FileVisitResult.CONTINUE
                }
                val relPath = projectDir.relativize(file).toString().replace('\\', '/')
                val fileName = file.fileName.toString()

                if (isUnderBuildLogic(relPath) ||
                    fileName in WHITELIST_FILENAMES ||
                    relPath in WHITELIST_RELATIVE_PATHS
                ) {
                    collected.add(relPath to file)
                }
                return FileVisitResult.CONTINUE
            }
        })

        val userGradleProps = userHomeDir?.resolve(".gradle")?.resolve("gradle.properties")
        if (userGradleProps != null && Files.isRegularFile(userGradleProps)) {
            collected.add("~/.gradle/gradle.properties" to userGradleProps)
        }

        collected.sortBy { it.first }
        return collected
    }

    private fun isUnderBuildLogic(relPath: String): Boolean {
        return relPath == "buildSrc" ||
            relPath.startsWith("buildSrc/") ||
            relPath == "build-logic" ||
            relPath.startsWith("build-logic/")
    }

    private fun updateFramed(digest: MessageDigest, key: String, value: String) {
        updateFramed(digest, key.toByteArray(Charsets.UTF_8), value.toByteArray(Charsets.UTF_8))
    }

    private fun updateFramed(digest: MessageDigest, keyBytes: ByteArray, contentBytes: ByteArray) {
        digest.update(ByteBuffer.allocate(4).putInt(keyBytes.size).array())
        digest.update(keyBytes)
        digest.update(ByteBuffer.allocate(4).putInt(contentBytes.size).array())
        digest.update(contentBytes)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

    private fun ByteArray.toHexString(): String {
        val sb = StringBuilder(size * 2)
        for (b in this) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }
}
