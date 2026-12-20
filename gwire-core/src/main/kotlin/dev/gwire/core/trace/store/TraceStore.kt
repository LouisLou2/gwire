package dev.gwire.core.trace.store

import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.cache.writeStringAtomically
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.SnapshotMatchKind
import dev.gwire.core.trace.model.TraceCodec
import dev.gwire.core.trace.model.TraceIndex
import dev.gwire.core.trace.model.TraceListEntry
import java.nio.file.Files
import java.nio.file.Path

data class SnapshotAssociation(
    val snapshotId: String?,
    val matchKind: SnapshotMatchKind,
    val configHash: String?
)

/**
 * Bounded, atomic storage for live [ExecutionTrace] sessions under `.gradle/gwire-cache/traces/`.
 * Never reads, rewrites, or invalidates deterministic `<sha256>.json` static snapshots.
 */
class TraceStore(
    val cacheDir: Path,
    private val maxTraces: Int = DEFAULT_MAX_TRACES
) {
    val tracesDir: Path = cacheDir.resolve(TRACES_SUBDIR)
    private val indexFile: Path = tracesDir.resolve(INDEX_FILE_NAME)

    constructor(cacheManager: SnapshotCacheManager, maxTraces: Int = DEFAULT_MAX_TRACES) : this(
        cacheDir = cacheManager.cacheDir,
        maxTraces = maxTraces
    )

    fun save(trace: ExecutionTrace): Path {
        val traceId = trace.metadata.traceId
        require(TraceCodec.isSafeTraceId(traceId)) { "Unsafe traceId: '$traceId'" }

        val normalized = TraceCodec.normalize(trace)
        val targetFile = tracesDir.resolve("$traceId$TRACE_EXTENSION")
        writeAtomically(targetFile, TraceCodec.encode(normalized))

        val newEntry = TraceCodec.toListEntry(normalized)
        val merged = readOrRebuildIndexEntries()
            .filterNot { it.traceId == traceId } + newEntry
        val sorted = merged.sortedWith(ENTRY_ORDER)

        val retained = if (sorted.size > maxTraces) {
            val evicted = sorted.subList(maxTraces, sorted.size)
            evicted.forEach { drop ->
                runCatching { Files.deleteIfExists(tracesDir.resolve("${drop.traceId}$TRACE_EXTENSION")) }
            }
            sorted.subList(0, maxTraces)
        } else {
            sorted
        }

        writeAtomically(indexFile, TraceCodec.json.encodeToString(TraceIndex(retained)))
        return targetFile
    }

    fun list(snapshotId: String? = null, limit: Int? = null): List<TraceListEntry> {
        val all = readOrRebuildIndexEntries()
        val filtered = if (snapshotId.isNullOrBlank()) {
            all
        } else {
            all.filter { it.snapshotId == snapshotId || it.configHash == snapshotId }
        }
        return if (limit != null && limit >= 0 && filtered.size > limit) {
            filtered.subList(0, limit)
        } else {
            filtered
        }
    }

    fun load(traceId: String): ExecutionTrace? {
        if (!TraceCodec.isSafeTraceId(traceId)) return null
        val file = tracesDir.resolve("$traceId$TRACE_EXTENSION")
        if (!Files.isRegularFile(file)) return null
        return runCatching { TraceCodec.decode(Files.readString(file, Charsets.UTF_8)) }.getOrNull()
    }

    fun latest(snapshotId: String? = null): ExecutionTrace? {
        return list(snapshotId = snapshotId).firstNotNullOfOrNull { entry -> load(entry.traceId) }
    }

    private fun readOrRebuildIndexEntries(): List<TraceListEntry> {
        if (!Files.isDirectory(tracesDir)) return emptyList()
        if (Files.isRegularFile(indexFile)) {
            val parsed = runCatching {
                TraceCodec.json.decodeFromString<TraceIndex>(Files.readString(indexFile, Charsets.UTF_8))
            }.getOrNull()
            if (parsed != null) {
                val present = parsed.entries.filter { entry ->
                    TraceCodec.isSafeTraceId(entry.traceId) &&
                        Files.isRegularFile(tracesDir.resolve("${entry.traceId}$TRACE_EXTENSION"))
                }
                if (present.size == parsed.entries.size) {
                    return present.sortedWith(ENTRY_ORDER)
                }
            }
        }
        return rebuildIndexFromDisk()
    }

    private fun rebuildIndexFromDisk(): List<TraceListEntry> {
        if (!Files.isDirectory(tracesDir)) return emptyList()
        val rebuilt = ArrayList<TraceListEntry>()
        Files.newDirectoryStream(tracesDir, "*$TRACE_EXTENSION").use { stream ->
            for (path in stream) {
                val name = path.fileName.toString()
                if (name.startsWith(".tmp-") || !Files.isRegularFile(path)) continue
                val trace = runCatching { TraceCodec.decode(Files.readString(path, Charsets.UTF_8)) }.getOrNull()
                    ?: continue
                rebuilt.add(TraceCodec.toListEntry(trace))
            }
        }
        val sorted = rebuilt.sortedWith(ENTRY_ORDER)
        if (sorted.isNotEmpty()) {
            runCatching {
                writeAtomically(indexFile, TraceCodec.json.encodeToString(TraceIndex(sorted)))
            }
        }
        return sorted
    }

    private fun writeAtomically(targetFile: Path, payload: String) {
        writeStringAtomically(targetFile, payload)
    }

    companion object {
        const val DEFAULT_MAX_TRACES = 20
        private const val TRACES_SUBDIR = "traces"
        private const val TRACE_EXTENSION = ".trace.json"
        private const val INDEX_FILE_NAME = "index.json"

        private val ENTRY_ORDER = compareByDescending<TraceListEntry> { it.recordedAt }
            .thenByDescending { it.traceId }

        fun resolveSnapshotAssociation(
            cacheManager: SnapshotCacheManager,
            requestedTasks: List<String>,
            explicitSnapshotId: String? = null,
            projectProperties: List<String> = emptyList()
        ): SnapshotAssociation {
            val computedHash = runCatching {
                cacheManager.computeConfigHash(requestedTasks, projectProperties)
            }.getOrNull()

            if (!explicitSnapshotId.isNullOrBlank()) {
                val explicitSnap = cacheManager.loadCachedSnapshotById(explicitSnapshotId)
                if (explicitSnap != null) {
                    return SnapshotAssociation(
                        snapshotId = explicitSnapshotId,
                        matchKind = SnapshotMatchKind.EXPLICIT,
                        configHash = computedHash
                    )
                }
            }

            if (computedHash != null && cacheManager.loadCachedSnapshotById(computedHash) != null) {
                return SnapshotAssociation(
                    snapshotId = computedHash,
                    matchKind = SnapshotMatchKind.LATEST_REQUEST_MATCH,
                    configHash = computedHash
                )
            }

            val normalizedReq = requestedTasks.sorted()
            val byTasks = cacheManager.listCachedSnapshots()
                .firstOrNull { it.requestedTasks.sorted() == normalizedReq }
            if (byTasks != null) {
                return SnapshotAssociation(
                    snapshotId = byTasks.id,
                    matchKind = SnapshotMatchKind.LATEST_REQUEST_MATCH,
                    configHash = computedHash
                )
            }

            return SnapshotAssociation(
                snapshotId = null,
                matchKind = SnapshotMatchKind.NONE,
                configHash = computedHash
            )
        }
    }
}
