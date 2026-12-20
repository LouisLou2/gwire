package dev.gwire.core.locator

import java.nio.file.Files
import java.nio.file.Path

/**
 * Discovers included convention plugin builds (`build-logic`, `buildSrc`, `includeBuild(...)`)
 * and scans their script/Kotlin sources when direct module declarations match via conventions.
 */
internal object ConventionPluginScanner {
    private val settingsNames = listOf("settings.gradle.kts", "settings.gradle")
    private val includeBuildRegex = Regex("""includeBuild\s*\(\s*["']([^"']+)["']\s*\)""")

    fun scanConventionBuilds(
        normalizedRoot: Path,
        conventionPlugins: List<String>,
        matchers: List<Regex>
    ): List<SourceMatch> {
        val searchRoots = discoverConventionRoots(normalizedRoot)
        if (searchRoots.isEmpty()) return emptyList()

        val simplePluginNames = conventionPlugins.map { it.substringAfterLast('.') }.toSet()
        val candidateFiles = ArrayList<Pair<Path, String?>>()

        for (root in searchRoots) {
            Files.walk(root, 8).use { stream ->
                stream.filter { Files.isRegularFile(it) }
                    .forEach { file ->
                        val fileName = file.fileName.toString()
                        val relToRoot = SourceLocator.toRelativePosix(normalizedRoot, file)
                        if (!fileName.endsWith(".kt") && !fileName.endsWith(".gradle.kts")) return@forEach
                        if ("/build/" in "/$relToRoot" || "/.gradle/" in "/$relToRoot") return@forEach
                        val matchedPlugin = matchFileToConventionPlugin(file, fileName, simplePluginNames)
                        if (matchedPlugin != null || "src/main/" in relToRoot) {
                            candidateFiles.add(file to matchedPlugin)
                        }
                    }
            }
        }

        // Prioritize files directly associated with one of the module's applied convention plugins first.
        val sortedCandidates = candidateFiles.sortedWith(
            compareBy<Pair<Path, String?>> { it.second == null }
                .thenBy { SourceLocator.toRelativePosix(normalizedRoot, it.first) }
        )

        val results = ArrayList<SourceMatch>()
        for ((file, pluginName) in sortedCandidates) {
            if (pluginName == null) continue
            results.addAll(
                SourceLocator.scanFile(
                    file,
                    SourceLocator.toRelativePosix(normalizedRoot, file),
                    file.toString(),
                    matchers,
                    pluginName
                )
            )
        }
        if (results.isNotEmpty()) return results.sortedWith(compareBy({ it.filePath }, { it.lineNumber }))

        // Fallback to shared helper Kotlin/script sources inside discovered convention roots.
        for ((file, pluginName) in sortedCandidates) {
            if (pluginName != null) continue
            results.addAll(
                SourceLocator.scanFile(
                    file,
                    SourceLocator.toRelativePosix(normalizedRoot, file),
                    file.toString(),
                    matchers,
                    conventionPluginName = null
                )
            )
        }
        return results.sortedWith(compareBy({ it.filePath }, { it.lineNumber }))
    }

    private fun discoverConventionRoots(normalizedRoot: Path): List<Path> {
        val roots = LinkedHashSet<Path>()
        listOf("build-logic", "buildSrc").forEach { dirName ->
            val candidate = normalizedRoot.resolve(dirName).normalize()
            if (Files.isDirectory(candidate)) roots.add(candidate)
        }
        for (settingsName in settingsNames) {
            val settingsFile = normalizedRoot.resolve(settingsName)
            if (!Files.isRegularFile(settingsFile)) continue
            val text = Files.readString(settingsFile, Charsets.UTF_8)
            for (match in includeBuildRegex.findAll(text)) {
                val rel = match.groupValues[1].trim()
                if (rel.isEmpty()) continue
                val candidate = normalizedRoot.resolve(rel).normalize()
                if (candidate.startsWith(normalizedRoot) && Files.isDirectory(candidate)) {
                    roots.add(candidate)
                }
            }
        }
        return roots.toList()
    }

    private fun matchFileToConventionPlugin(
        file: Path,
        fileName: String,
        simplePluginNames: Set<String>
    ): String? {
        val stem = fileName.removeSuffix(".gradle.kts").removeSuffix(".kt")
        if (stem in simplePluginNames) return stem
        val content = runCatching { Files.readString(file, Charsets.UTF_8) }.getOrNull() ?: return null
        for (name in simplePluginNames) {
            if (Regex("""\bclass\s+${Regex.escape(name)}\b""").containsMatchIn(content)) {
                return name
            }
        }
        return null
    }
}
