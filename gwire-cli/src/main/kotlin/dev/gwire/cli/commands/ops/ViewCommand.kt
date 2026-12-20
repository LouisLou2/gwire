package dev.gwire.cli.commands.ops

import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextColors.yellow
import dev.gwire.cli.commands.SnapshotQueryCommand
import dev.gwire.cli.commands.query.ExplainCommand
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

class ViewCommand : SnapshotQueryCommand(name = "view") {
    override fun help(context: Context): String =
        "Browse tasks interactively with fzf and explain the selection."

    override fun run() {
        val (snapshot, resolvedFile) = resolveSnapshot()
        val sortedNodes = snapshot.nodes.sortedBy { it.path }

        val fzfExecutable = findOnPath("fzf")
        if (fzfExecutable == null) {
            terminal.println(cyan("Tasks in ${snapshot.rootProject} (${sortedNodes.size}):"))
            sortedNodes.forEach { node ->
                terminal.println("  ${node.path}  ${gray("[${node.module}]")}  in=${node.inDegree} out=${node.outDegree}")
            }
            terminal.println("")
            terminal.println(
                yellow("Tip: 'fzf' is not installed on PATH. Install fzf for interactive filtering with live 'gwire explain' preview."),
                stderr = true
            )
            return
        }

        val previewCmd = buildPreviewCommand(resolvedFile)
        val process = ProcessBuilder(
            fzfExecutable,
            "--ansi",
            "--delimiter=\t",
            "--with-nth=1,2,3",
            "--preview=$previewCmd"
        )
            .redirectError(ProcessBuilder.Redirect.INHERIT)
            .start()

        process.outputStream.bufferedWriter().use { writer ->
            sortedNodes.forEach { node ->
                writer.write("${node.path}\t[${node.module}]\tin=${node.inDegree},out=${node.outDegree}\n")
            }
        }

        val selectedLine = process.inputStream.bufferedReader().readText().trim()
        val exitCode = process.waitFor()
        if (exitCode == 0 && selectedLine.isNotEmpty()) {
            val selectedTask = selectedLine.substringBefore('\t')
            val explainArgs = ArrayList<String>()
            explainArgs.add(selectedTask)
            if (resolvedFile != null) {
                explainArgs.add("--snapshot")
                explainArgs.add(resolvedFile.toString())
            } else if (forRoot != null) {
                explainArgs.add("--for")
                explainArgs.add(forRoot!!)
            } else {
                explainArgs.add("--project")
                explainArgs.add(projectDir.toString())
            }
            ExplainCommand().main(explainArgs)
        }
    }

    private fun buildPreviewCommand(resolvedFile: Path?): String {
        val gwireBin = findOnPath("gwire") ?: "gwire"
        val sourceFlag = if (resolvedFile != null) {
            "--snapshot '${resolvedFile.toString().replace("'", "'\\''")}'"
        } else if (forRoot != null) {
            "--for '${forRoot!!.replace("'", "'\\''")}'"
        } else {
            "--project '${projectDir.toString().replace("'", "'\\''")}'"
        }
        return "$gwireBin explain {1} $sourceFlag"
    }

    private fun findOnPath(binaryName: String): String? {
        val pathEnv = System.getenv("PATH") ?: return null
        for (dir in pathEnv.split(File.pathSeparatorChar)) {
            if (dir.isBlank()) continue
            val candidate = Path.of(dir, binaryName)
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return candidate.toAbsolutePath().toString()
            }
        }
        return null
    }
}
