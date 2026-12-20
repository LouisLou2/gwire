package dev.gwire.core.cache

import dev.gwire.core.model.TaskGraphSnapshot
import kotlinx.serialization.Serializable
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

data class CacheResolution(
    val snapshot: TaskGraphSnapshot,
    val cacheFile: Path,
    val configHash: String,
    val cacheHit: Boolean
)

data class CacheStatus(
    val stale: Boolean,
    val currentHash: String,
    val snapshotHash: String
)

@Serializable
data class CachedSnapshotMeta(
    val id: String,
    val fileName: String,
    val rootProject: String,
    val requestedTasks: List<String>,
    val generatedAt: String? = null,
    val gradleVersion: String? = null,
    val extractorVersion: String? = null,
    val hooksFired: Boolean? = null,
    val gitBranch: String? = null,
    val gitShortSha: String? = null,
    val nodeCount: Int,
    val edgeCount: Int,
    val hasConfigurationAvoidance: Boolean = false,
    val isActive: Boolean = false
)

/**
 * Writes UTF-8 [content] to [targetFile] via a sibling temp file and atomic rename,
 * falling back to standard replacement when the filesystem rejects `ATOMIC_MOVE`.
 */
fun writeStringAtomically(targetFile: Path, content: String, tempPrefix: String = ".tmp-") {
    val parent = targetFile.parent
    if (parent != null) {
        Files.createDirectories(parent)
    }
    val tempFile = Files.createTempFile(parent ?: Path.of("."), "$tempPrefix${targetFile.fileName}-", ".tmp")
    try {
        Files.writeString(tempFile, content, Charsets.UTF_8)
        try {
            Files.move(
                tempFile,
                targetFile,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: IOException) {
            Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        runCatching { Files.deleteIfExists(tempFile) }
    }
}
