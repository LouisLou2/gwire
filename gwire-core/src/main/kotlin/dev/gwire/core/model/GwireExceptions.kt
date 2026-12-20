package dev.gwire.core.model

/**
 * Thrown when a serialized snapshot uses an unsupported [TaskGraphSnapshot.schemaVersion].
 */
class UnsupportedSchemaException(
    val foundVersion: Int?,
    message: String = "Snapshot schema v${foundVersion ?: "unknown"} is incompatible with v$CURRENT_SCHEMA_VERSION. Run 'gwire snapshot <root> --refresh'."
) : RuntimeException(message)

const val MISSING_SNAPSHOT_MESSAGE: String =
    "No cached snapshot found for this project.\n" +
        "Capture the Gradle task you normally build first (dry-run, zero compilation), for example:\n" +
        "  gwire snapshot                      # discover candidate tasks\n" +
        "  gwire snapshot :app:assembleDebug   # Android app\n" +
        "  gwire snapshot jar                  # JVM library\n" +
        "  gwire snapshot assemble             # General Gradle project"

/**
 * Thrown when no cached snapshot is available and no `--for` root task was specified.
 */
class SnapshotNotFoundException(
    message: String = MISSING_SNAPSHOT_MESSAGE
) : RuntimeException(message)

/**
 * Thrown when live Gradle Tooling API graph extraction fails or project prerequisites are missing.
 */
class GraphExtractionException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)
