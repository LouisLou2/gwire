package dev.gwire.core.cache

import dev.gwire.core.collector.GradleDaemonClient
import dev.gwire.core.model.CURRENT_EXTRACTOR_VERSION
import dev.gwire.core.model.MISSING_SNAPSHOT_MESSAGE
import dev.gwire.core.model.SnapshotCodec
import dev.gwire.core.model.SnapshotNotFoundException
import dev.gwire.core.model.TaskGraphSnapshot
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Instant

/**
 * Manages cache storage, atomic writes, LRU pruning, and the Zero-Guessing CLI State Machine
 * in `.gradle/gwire-cache/<sha256>.json`. Whitelist hashing lives in [BuildInputHasher].
 */
class SnapshotCacheManager(
    projectDir: Path,
    private val extractor: SnapshotExtractor = GradleDaemonClient(),
    private val extractorVersion: String = CURRENT_EXTRACTOR_VERSION,
    private val userHomeDir: Path? = Path.of(System.getProperty("user.home")),
    private val maxCachedSnapshots: Int = DEFAULT_MAX_CACHED_SNAPSHOTS,
    private val initScriptBytesProvider: () -> ByteArray = { GradleDaemonClient.loadInitScriptBytes() }
) {
    val projectDir: Path = projectDir.toAbsolutePath().normalize()
    val cacheDir: Path = this.projectDir.resolve(".gradle").resolve("gwire-cache")

    /**
     * Resolves a snapshot for the given [requestedTasks], returning a cached hit unless
     * [refresh] is true or the build-config fingerprint changed.
     */
    fun snapshot(
        requestedTasks: List<String>,
        projectProperties: List<String> = emptyList(),
        refresh: Boolean = false,
        offline: Boolean = false
    ): CacheResolution {
        require(requestedTasks.isNotEmpty()) { "At least one root task is required." }

        val normalizedProps = GradleDaemonClient.normalizeProjectProperties(projectProperties)
        val configHash = computeConfigHash(requestedTasks, normalizedProps)
        val targetFile = cacheDir.resolve("$configHash.json")

        if (!refresh && Files.isRegularFile(targetFile)) {
            val cached = readAndValidate(targetFile)
            touchFile(targetFile)
            return CacheResolution(
                snapshot = cached,
                cacheFile = targetFile,
                configHash = configHash,
                cacheHit = true
            )
        }

        val extracted = extractor.extract(this.projectDir, requestedTasks, normalizedProps, offline)
        val normalizedSnapshot = SnapshotCodec.normalize(extracted)
        writeSnapshotAtomically(targetFile, normalizedSnapshot)
        pruneOldestIfNeeded()

        return CacheResolution(
            snapshot = normalizedSnapshot,
            cacheFile = targetFile,
            configHash = configHash,
            cacheHit = false
        )
    }

    /**
     * Implements the Zero-Guessing CLI State Machine:
     * - Cold start (no cache and [forRootTask] == null): throws [SnapshotNotFoundException].
     * - Warm project: uses cached snapshot on hash match, or refreshes using known root tasks.
     */
    fun resolveForQuery(forRootTask: String? = null): CacheResolution {
        if (forRootTask != null) {
            return snapshot(requestedTasks = listOf(forRootTask))
        }

        val latestFile = findLatestCacheFile()
            ?: throw SnapshotNotFoundException(MISSING_SNAPSHOT_MESSAGE)

        val latestSnapshot = readAndValidate(latestFile)
        val knownRoots = latestSnapshot.requestedTasks
        if (knownRoots.isEmpty()) {
            throw SnapshotNotFoundException("Cached snapshot has no requestedTasks.\n$MISSING_SNAPSHOT_MESSAGE")
        }

        val knownFlags = latestSnapshot.collector?.flags.orEmpty()
        val currentHash = computeConfigHash(knownRoots, knownFlags)
        val latestHash = latestFile.fileName.toString().removeSuffix(".json")

        if (currentHash == latestHash) {
            touchFile(latestFile)
            return CacheResolution(
                snapshot = latestSnapshot,
                cacheFile = latestFile,
                configHash = currentHash,
                cacheHit = true
            )
        }

        return snapshot(requestedTasks = knownRoots, projectProperties = knownFlags)
    }

    fun currentStatus(
        activeHash: String,
        requestedTasks: List<String>,
        projectProperties: List<String> = emptyList()
    ): CacheStatus {
        val currentHash = computeConfigHash(requestedTasks, projectProperties)
        return CacheStatus(
            stale = currentHash != activeHash,
            currentHash = currentHash,
            snapshotHash = activeHash
        )
    }

    fun computeConfigHash(
        requestedTasks: List<String>,
        projectProperties: List<String> = emptyList()
    ): String {
        return BuildInputHasher.computeConfigHash(
            projectDir = projectDir,
            userHomeDir = userHomeDir,
            extractorVersion = extractorVersion,
            initScriptBytes = initScriptBytesProvider(),
            requestedTasks = requestedTasks,
            projectProperties = projectProperties
        )
    }

    fun readAndValidate(snapshotFile: Path): TaskGraphSnapshot {
        return SnapshotCodec.decode(Files.readString(snapshotFile, Charsets.UTF_8))
    }

    fun listCachedSnapshots(activeHash: String? = null): List<CachedSnapshotMeta> {
        val files = listSortedCacheFiles()
        val entries = ArrayList<CachedSnapshotMeta>(files.size)
        for (file in files) {
            val fileName = file.fileName.toString()
            val id = fileName.removeSuffix(".json")
            val snap = runCatching { readAndValidate(file) }.getOrNull() ?: continue
            entries.add(
                CachedSnapshotMeta(
                    id = id,
                    fileName = fileName,
                    rootProject = snap.rootProject,
                    requestedTasks = snap.requestedTasks,
                    generatedAt = snap.generatedAt,
                    gradleVersion = snap.collector?.gradleVersion,
                    extractorVersion = snap.collector?.extractorVersion,
                    hooksFired = snap.collector?.hooksFired,
                    gitBranch = snap.collector?.gitBranch,
                    gitShortSha = snap.collector?.gitShortSha,
                    nodeCount = snap.nodes.size,
                    edgeCount = snap.edges.size,
                    hasConfigurationAvoidance = snap.configurationAvoidance != null,
                    isActive = activeHash != null && id == activeHash
                )
            )
        }
        return entries
    }

    fun loadCachedSnapshotById(id: String): TaskGraphSnapshot? {
        if (!SAFE_CACHE_ID_REGEX.matches(id)) {
            return null
        }
        val candidate = cacheDir.resolve("$id.json")
        if (!Files.isRegularFile(candidate)) {
            return null
        }
        return readAndValidate(candidate)
    }

    private fun listSortedCacheFiles(): List<Path> {
        if (!Files.isDirectory(cacheDir)) return emptyList()
        val files = ArrayList<Path>()
        Files.newDirectoryStream(cacheDir, "*.json").use { stream ->
            for (entry in stream) {
                if (!entry.fileName.toString().startsWith(".tmp-") && Files.isRegularFile(entry)) {
                    files.add(entry)
                }
            }
        }
        files.sortWith(
            compareByDescending<Path> { Files.getLastModifiedTime(it) }
                .thenBy { it.fileName.toString() }
        )
        return files
    }

    private fun findLatestCacheFile(): Path? = listSortedCacheFiles().firstOrNull()

    private fun writeSnapshotAtomically(targetFile: Path, snapshot: TaskGraphSnapshot) {
        writeStringAtomically(targetFile, SnapshotCodec.encode(snapshot))
    }

    private fun pruneOldestIfNeeded() {
        val files = listSortedCacheFiles()
        if (files.size <= maxCachedSnapshots) return
        for (idx in maxCachedSnapshots until files.size) {
            runCatching { Files.deleteIfExists(files[idx]) }
        }
    }

    private fun touchFile(file: Path) {
        runCatching {
            Files.setLastModifiedTime(file, FileTime.from(Instant.now()))
        }
    }

    companion object {
        const val DEFAULT_MAX_CACHED_SNAPSHOTS = 20
        private val SAFE_CACHE_ID_REGEX = Regex("^[A-Za-z0-9_-]{8,128}$")
    }
}
