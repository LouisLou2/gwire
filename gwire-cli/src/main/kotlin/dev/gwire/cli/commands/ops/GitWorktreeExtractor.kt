package dev.gwire.cli.commands.ops

import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.model.TaskGraphSnapshot
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Extracts a baseline [TaskGraphSnapshot] at an arbitrary local git ref inside a temporary
 * detached worktree, always cleaning up the worktree afterward.
 */
internal object GitWorktreeExtractor {
    fun extractAtRef(
        projectDir: Path,
        baseRef: String,
        requestedTasks: List<String>,
        projectProperties: List<String> = emptyList(),
        onProgress: (String) -> Unit = {}
    ): Pair<TaskGraphSnapshot, String> {
        val absProjectDir = projectDir.toAbsolutePath().normalize()
        val topLevelRes = runGit(absProjectDir, listOf("rev-parse", "--show-toplevel"))
        if (topLevelRes.exitCode != 0) {
            throw IllegalStateException(
                "Unable to resolve git repository at $absProjectDir: ${topLevelRes.output.trim()}"
            )
        }
        val repoRoot = Path.of(topLevelRes.output.trim()).toAbsolutePath().normalize()
        val relSubProject = repoRoot.relativize(absProjectDir)

        val refRes = runGit(repoRoot, listOf("rev-parse", "--verify", "--quiet", "$baseRef^{commit}"))
        if (refRes.exitCode != 0) {
            throw IllegalArgumentException(
                "Git ref '$baseRef' was not found locally in $repoRoot. Run 'git fetch' or pass a valid local ref."
            )
        }
        val commitSha = refRes.output.trim()
        val shortSha = commitSha.take(7)

        val worktreeDir = Files.createTempDirectory("gwire-worktree-")
        val addRes = runGit(repoRoot, listOf("worktree", "add", "--detach", worktreeDir.toString(), commitSha))
        if (addRes.exitCode != 0) {
            deleteRecursively(worktreeDir)
            throw IllegalStateException(
                "Failed to create git worktree for '$baseRef' ($shortSha): ${addRes.output.trim()}"
            )
        }

        try {
            val targetProjectDir = worktreeDir.resolve(relSubProject).normalize()
            if (!Files.isDirectory(targetProjectDir)) {
                throw IllegalStateException(
                    "Project directory '$relSubProject' does not exist at $baseRef ($shortSha)."
                )
            }
            onProgress("extracting baseline at $baseRef ($shortSha) for ${requestedTasks.joinToString(" ")}...")
            val resolution = SnapshotCacheManager(projectDir = targetProjectDir).snapshot(
                requestedTasks = requestedTasks,
                projectProperties = projectProperties
            )
            return resolution.snapshot to shortSha
        } finally {
            runGit(repoRoot, listOf("worktree", "remove", "--force", worktreeDir.toString()))
            deleteRecursively(worktreeDir)
        }
    }

    private data class GitResult(val exitCode: Int, val output: String)

    private fun runGit(workingDir: Path, args: List<String>): GitResult {
        val process = try {
            ProcessBuilder(listOf("git") + args)
                .directory(workingDir.toFile())
                .redirectErrorStream(true)
                .start()
        } catch (ex: IOException) {
            throw IllegalStateException("Git CLI is required for --base-ref but failed to launch: ${ex.message}", ex)
        }
        val output = process.inputStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        return GitResult(exitCode = exitCode, output = output)
    }

    private fun deleteRecursively(root: Path) {
        if (!Files.exists(root)) return
        runCatching {
            Files.walk(root).use { stream ->
                stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }
}
