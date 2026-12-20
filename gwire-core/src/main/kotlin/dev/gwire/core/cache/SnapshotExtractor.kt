package dev.gwire.core.cache

import dev.gwire.core.model.TaskGraphSnapshot
import java.nio.file.Path

/**
 * Abstraction for extracting a live [TaskGraphSnapshot] from a Gradle project directory.
 */
fun interface SnapshotExtractor {
    fun extract(
        projectDir: Path,
        requestedTasks: List<String>,
        projectProperties: List<String>,
        offline: Boolean
    ): TaskGraphSnapshot
}
