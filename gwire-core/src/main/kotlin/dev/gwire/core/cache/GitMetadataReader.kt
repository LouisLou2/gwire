package dev.gwire.core.cache

import java.nio.file.Files
import java.nio.file.Path

data class GitHeadInfo(
    val branch: String? = null,
    val shortSha: String? = null
)

/**
 * Fail-open, process-free reader extracting git branch and short commit SHA directly from `.git/HEAD`.
 */
object GitMetadataReader {
    fun read(projectDir: Path): GitHeadInfo {
        return runCatching { readInternal(projectDir.toAbsolutePath().normalize()) }
            .getOrDefault(GitHeadInfo())
    }

    private fun readInternal(startDir: Path): GitHeadInfo {
        val gitDir = findGitDir(startDir) ?: return GitHeadInfo()
        val headFile = gitDir.resolve("HEAD")
        if (!Files.isRegularFile(headFile)) return GitHeadInfo()

        val headContent = Files.readString(headFile, Charsets.UTF_8).trim()
        if (headContent.isEmpty()) return GitHeadInfo()

        if (!headContent.startsWith("ref:")) {
            val sha = headContent.takeIf { it.length >= 7 }?.take(7)
            return GitHeadInfo(branch = null, shortSha = sha)
        }

        val refPath = headContent.removePrefix("ref:").trim()
        val branch = if (refPath.startsWith("refs/heads/")) {
            refPath.removePrefix("refs/heads/")
        } else {
            refPath
        }

        val commonDir = resolveCommonDir(gitDir)
        val sha = resolveRefSha(gitDir, commonDir, refPath)?.take(7)
        return GitHeadInfo(branch = branch, shortSha = sha)
    }

    private fun findGitDir(startDir: Path): Path? {
        var current: Path? = startDir
        while (current != null) {
            val candidate = current.resolve(".git")
            if (Files.isDirectory(candidate)) {
                return candidate
            }
            if (Files.isRegularFile(candidate)) {
                val content = Files.readString(candidate, Charsets.UTF_8).trim()
                if (content.startsWith("gitdir:")) {
                    val rawTarget = content.removePrefix("gitdir:").trim()
                    val resolved = current.resolve(rawTarget).normalize()
                    if (Files.isDirectory(resolved)) return resolved
                }
            }
            current = current.parent
        }
        return null
    }

    private fun resolveCommonDir(gitDir: Path): Path {
        val commonFile = gitDir.resolve("commondir")
        if (!Files.isRegularFile(commonFile)) return gitDir
        val rel = Files.readString(commonFile, Charsets.UTF_8).trim()
        if (rel.isEmpty()) return gitDir
        val candidate = gitDir.resolve(rel).normalize()
        return if (Files.isDirectory(candidate)) candidate else gitDir
    }

    private fun resolveRefSha(gitDir: Path, commonDir: Path, refPath: String): String? {
        val looseCandidates = listOf(gitDir.resolve(refPath), commonDir.resolve(refPath))
        for (loose in looseCandidates) {
            if (Files.isRegularFile(loose)) {
                val value = Files.readString(loose, Charsets.UTF_8).trim()
                if (value.isNotEmpty()) return value
            }
        }
        val packed = commonDir.resolve("packed-refs")
        if (Files.isRegularFile(packed)) {
            for (line in Files.readAllLines(packed, Charsets.UTF_8)) {
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("^")) continue
                val spaceIdx = trimmed.indexOf(' ')
                if (spaceIdx > 0) {
                    val sha = trimmed.substring(0, spaceIdx)
                    val targetRef = trimmed.substring(spaceIdx + 1).trim()
                    if (targetRef == refPath) return sha
                }
            }
        }
        return null
    }
}
