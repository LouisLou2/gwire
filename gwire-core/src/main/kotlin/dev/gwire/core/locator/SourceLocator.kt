package dev.gwire.core.locator

import dev.gwire.core.analysis.rules.PluginAttributor
import java.nio.file.Files
import java.nio.file.Path

/**
 * Filesystem declaration scanner checking the consumer module's build script and any matching
 * included-build convention plugin sources via [ConventionPluginScanner].
 */
object SourceLocator {
    private val buildScriptNames = listOf("build.gradle.kts", "build.gradle")

    fun locate(
        projectDir: Path,
        fromModule: String,
        toModule: String,
        fromModulePlugins: List<String> = emptyList()
    ): SourceLocationResult {
        val normalizedRoot = projectDir.toAbsolutePath().normalize()
        val conventionPlugins = PluginAttributor.conventionPlugins(fromModulePlugins)
        val moduleDir = resolveModuleDir(normalizedRoot, fromModule)
            ?: return SourceLocationResult(
                fromModule = fromModule,
                toModule = toModule,
                status = SourceLocationStatus.BUILD_FILE_NOT_FOUND,
                conventionPlugins = conventionPlugins
            )

        val buildFile = buildScriptNames.map { moduleDir.resolve(it) }.firstOrNull { Files.isRegularFile(it) }
            ?: return SourceLocationResult(
                fromModule = fromModule,
                toModule = toModule,
                status = SourceLocationStatus.BUILD_FILE_NOT_FOUND,
                conventionPlugins = conventionPlugins
            )

        val relPath = toRelativePosix(normalizedRoot, buildFile)
        val absPath = buildFile.toString()
        val matchers = buildMatchers(toModule)

        val directMatches = scanFile(buildFile, relPath, absPath, matchers, conventionPluginName = null)
        if (directMatches.isNotEmpty()) {
            val primary = directMatches.first()
            return SourceLocationResult(
                fromModule = fromModule,
                toModule = toModule,
                status = SourceLocationStatus.FOUND_DIRECT,
                buildFilePath = primary.filePath,
                absoluteFilePath = primary.absoluteFilePath,
                lineNumber = primary.lineNumber,
                snippet = primary.snippet,
                matches = directMatches,
                conventionPlugins = conventionPlugins
            )
        }

        if (conventionPlugins.isNotEmpty()) {
            val conventionMatches = ConventionPluginScanner.scanConventionBuilds(
                normalizedRoot,
                conventionPlugins,
                matchers
            )
            if (conventionMatches.isNotEmpty()) {
                val primary = conventionMatches.first()
                return SourceLocationResult(
                    fromModule = fromModule,
                    toModule = toModule,
                    status = SourceLocationStatus.FOUND_IN_CONVENTION_PLUGIN,
                    buildFilePath = primary.filePath,
                    absoluteFilePath = primary.absoluteFilePath,
                    lineNumber = primary.lineNumber,
                    snippet = primary.snippet,
                    matches = conventionMatches,
                    conventionPlugins = conventionPlugins
                )
            }
        }

        return SourceLocationResult(
            fromModule = fromModule,
            toModule = toModule,
            status = SourceLocationStatus.DECLARED_VIA_CONVENTION_OR_EXTERNAL,
            buildFilePath = relPath,
            absoluteFilePath = absPath,
            conventionPlugins = conventionPlugins
        )
    }

    internal fun scanFile(
        file: Path,
        relPath: String,
        absPath: String,
        matchers: List<Regex>,
        conventionPluginName: String?
    ): List<SourceMatch> {
        val lines = runCatching { Files.readAllLines(file, Charsets.UTF_8) }.getOrDefault(emptyList())
        val hits = ArrayList<SourceMatch>()
        for ((idx, rawLine) in lines.withIndex()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("/*") || trimmed.startsWith("*")) {
                continue
            }
            if (matchers.any { it.containsMatchIn(rawLine) }) {
                hits.add(
                    SourceMatch(
                        filePath = relPath,
                        absoluteFilePath = absPath,
                        lineNumber = idx + 1,
                        snippet = trimmed,
                        conventionPluginName = conventionPluginName
                    )
                )
            }
        }
        return hits
    }

    internal fun toRelativePosix(root: Path, file: Path): String =
        root.relativize(file).toString().replace('\\', '/')

    private fun resolveModuleDir(normalizedRoot: Path, modulePath: String): Path? {
        if (modulePath == ":") return normalizedRoot
        val segments = modulePath.trimStart(':').split(':').filter { it.isNotEmpty() }
        var current = normalizedRoot
        for (segment in segments) {
            if (segment == "." || segment == ".." || '/' in segment || '\\' in segment) return null
            current = current.resolve(segment)
        }
        val normalized = current.normalize()
        return if (normalized.startsWith(normalizedRoot)) normalized else null
    }

    private fun buildMatchers(toModule: String): List<Regex> {
        val escapedModule = Regex.escape(toModule)
        val matchers = ArrayList<Regex>(2)
        matchers.add(Regex("""project\s*\(\s*["']$escapedModule["']\s*\)"""))
        val accessor = buildTypeSafeAccessor(toModule)
        if (accessor != null) {
            matchers.add(Regex("""\b${Regex.escape(accessor)}\b"""))
        }
        return matchers
    }

    internal fun buildTypeSafeAccessor(modulePath: String): String? {
        val segments = modulePath.trimStart(':').split(':').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return null
        val camelSegments = segments.map { segment ->
            val parts = segment.split('-', '_').filter { it.isNotEmpty() }
            if (parts.isEmpty()) return null
            buildString {
                append(parts.first().lowercase())
                for (i in 1 until parts.size) {
                    append(parts[i].lowercase().replaceFirstChar { it.uppercase() })
                }
            }
        }
        return "projects." + camelSegments.joinToString(".")
    }
}
