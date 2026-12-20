package dev.gwire.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.versionOption
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.cli.commands.ops.CacheDoctorCommand
import dev.gwire.cli.commands.ops.DiffCommand
import dev.gwire.cli.commands.ops.McpCommand
import dev.gwire.cli.commands.ops.RunCommand
import dev.gwire.cli.commands.ops.SnapshotCommand
import dev.gwire.cli.commands.ops.TracesCommand
import dev.gwire.cli.commands.ops.UiCommand
import dev.gwire.cli.commands.ops.ViewCommand
import dev.gwire.cli.commands.query.BlastRadiusCommand
import dev.gwire.cli.commands.query.ExplainCommand
import dev.gwire.cli.commands.query.HealthCommand
import dev.gwire.cli.commands.query.HotspotsCommand
import dev.gwire.cli.commands.query.ModulesCommand
import dev.gwire.cli.commands.query.PathCommand
import dev.gwire.cli.commands.query.SnapshotsCommand
import dev.gwire.cli.commands.query.WhyCommand

class WireCommand : CliktCommand(name = "gwire") {
    init {
        versionOption("0.1.0", message = { "gwire v$it - Gradle Static Task & Artifact Wiring Debugger" })
    }

    override fun help(context: Context): String =
        "Zero-plugin Gradle static dependency debugger, live-run profiler, and MCP server."

    override fun run() = Unit
}

class VersionCommand : CliktCommand(name = "version") {
    private val terminal = Terminal()

    override fun help(context: Context): String = "Print gwire version information."

    override fun run() {
        terminal.println(cyan("gwire v0.1.0 - Gradle Static Task & Artifact Wiring Debugger"))
    }
}

fun main(args: Array<String>) = WireCommand()
    .subcommands(
        VersionCommand(),
        SnapshotCommand(),
        SnapshotsCommand(),
        WhyCommand(),
        PathCommand(),
        DiffCommand(),
        ExplainCommand(),
        ModulesCommand(),
        HotspotsCommand(),
        BlastRadiusCommand(),
        HealthCommand(),
        ViewCommand(),
        UiCommand(),
        McpCommand(),
        RunCommand(),
        TracesCommand(),
        CacheDoctorCommand()
    )
    .main(args)
