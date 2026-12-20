package dev.gwire.cli.commands.ops

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import dev.gwire.mcp.McpStdioServer
import dev.gwire.mcp.McpToolDispatcher
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.nio.file.Path

/**
 * Starts the `gwire` Model Context Protocol (MCP) server over stdio JSON-RPC 2.0.
 */
class McpCommand : CliktCommand(name = "mcp") {
    override fun help(context: Context): String =
        "Run the stdio JSON-RPC 2.0 MCP server for AI coding agents."

    private val forRoot by option("--for", help = "Root task for snapshot resolution")
    private val snapshotFile by option("-s", "--snapshot", help = "Read from explicit snapshot JSON file")
        .path(canBeDir = false)
    private val projectDir by option("--project", "-p", help = "Gradle project directory")
        .path(mustExist = true, canBeFile = false)
        .default(Path.of("").toAbsolutePath().normalize())

    override fun run() {
        val dispatcher = McpToolDispatcher(
            projectDir = projectDir,
            snapshotFile = snapshotFile,
            forRoot = forRoot
        )
        val reader = BufferedReader(InputStreamReader(System.`in`, Charsets.UTF_8))
        val writer = PrintWriter(OutputStreamWriter(System.out, Charsets.UTF_8), true)
        val err = PrintWriter(OutputStreamWriter(System.err, Charsets.UTF_8), true)
        McpStdioServer(reader, writer, err, dispatcher).run()
    }
}
