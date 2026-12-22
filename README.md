# `gwire` — Zero-Plugin Gradle MCP & Static Dependency Debugger

`gwire` analyzes Gradle task, artifact, and live-run dependency graphs **without modifying `build.gradle.kts`**, **without compiling source code** (for static queries), and **without log parsing**. One pure analysis engine (`:gwire-core`) powers three isolated surfaces:

1. **MCP Server (`:gwire-mcp`)**: Zero-dependency stdio JSON-RPC 2.0 server (`gwire mcp`) exposing 12 bounded, read-only tools for AI coding agents.
2. **CLI & CI (`:gwire-cli`)**: Fast cached diagnostics (`why`, `path`, `diff --ci`, `explain`, `modules`, `hotspots`, `blast-radius`, `health`, `snapshots`, `run`, `traces`, `cache-doctor`, `view`).
3. **Offline Web UI (`:gwire-server` + `gwire-ui`)**: Loopback-only (`127.0.0.1`) offline React + Cytoscape + `elkjs` Web Worker workspace (`Architecture`, `Diagnostics`, `Live Run`).

![gwire Modules Graph on Now in Android](.github/assets/modules-graph.png)

*Module dependency graph on `nowinandroid` (`:app:assembleDemoDebug`) with inline `app/build.gradle.kts:79` source attribution and `OBSERVED` / `INFERRED` task bridge breakdown.*

| Live Run Concurrency Timeline | Task-Level Dependency Graph |
| :---: | :---: |
| ![gwire Live Run Timeline](.github/assets/live-run-timeline.png) | ![gwire Task Graph](.github/assets/task-graph.png) |
| *CC-safe runtime timeline (zero `--init-script`, zero `--info`) highlighting the wall-clock critical path and task execution reasons.* | *Drill-down into `:app` tasks showing `Fan-In` / `Fan-Out`, `ARTIFACT_BRIDGE` / `TRANSFORM_BRIDGE` edges, and live execution spans.* |

---

## Architecture (4-Module Diamond)

```text
:gwire-cli  ──► :gwire-mcp    ──► :gwire-core
            ──► :gwire-server ──► :gwire-core (embeds offline gwire-ui/dist)
            ──► :gwire-core
```

See below for installation, MCP setup, CI integration, and verified baselines.

---

## Installation

Requires **JDK 21+** on `PATH` (your target Gradle/Android project can use any supported JDK).

### Homebrew (macOS / Linux)

```bash
brew install LouisLou2/tap/gwire
```

### One-Line Installer (Linux / macOS)

```bash
curl -fsSL https://raw.githubusercontent.com/LouisLou2/gwire/main/scripts/install.sh | sh
```

### Manual Archive (Linux / macOS / Windows)

Download `gwire-<version>.tar.gz` or `gwire-<version>.zip` (plus `checksums.txt`) from [GitHub Releases](https://github.com/LouisLou2/gwire/releases), extract it, and add `bin/` to your `PATH`.

### Build From Source

```bash
./gradlew installDist
GWIRE=$PWD/gwire-cli/build/install/gwire/bin/gwire
```

### Uninstall

- **Homebrew**: `brew uninstall gwire`
- **One-line installer**: `curl -fsSL https://raw.githubusercontent.com/LouisLou2/gwire/main/scripts/install.sh | sh -s -- --uninstall`
- **Optional data cleanup**: `rm -rf ~/.config/gwire` and `.gradle/gwire-cache` inside target Gradle projects.

## Quickstart

```bash
# 1. Capture static task graph snapshot (zero compilation, --dry-run)
#    Omit the task name to discover candidate build tasks interactively
cd /path/to/gradle-project
gwire snapshot
# or specify directly:
gwire snapshot :app:assembleDemoDebug

# 2. Query cached snapshot (< 50ms in-memory analysis)
gwire snapshots
gwire why :core:model:jar
gwire path :app :core:model
gwire explain :app:compileDemoDebugKotlin
gwire modules
gwire hotspots --top 10
gwire blast-radius :core:model:jar
gwire health --all
gwire diff baseline.json --ci

# 3. Record live telemetry without --init-script or --info (preserves CC hits)
gwire run :app:assembleDemoDebug
gwire traces
gwire cache-doctor --all

# 4. Launch offline Web UI on 127.0.0.1
gwire ui
```

---

## MCP Setup for AI Coding Agents (`gwire mcp`)

### Claude Code (`.mcp.json`)

```json
{
  "mcpServers": {
    "gwire": {
      "command": "/path/to/gwire",
      "args": ["mcp", "-p", "/path/to/gradle-project"]
    }
  }
}
```

### Gemini CLI (`~/.gemini/settings.json`)

```json
{
  "mcpServers": {
    "gwire": {
      "command": "/path/to/gwire",
      "args": ["mcp", "-p", "/path/to/gradle-project"]
    }
  }
}
```

### Codex (`~/.codex/config.toml`)

```toml
[mcp_servers.gwire]
command = "/path/to/gwire"
args = ["mcp", "-p", "/path/to/gradle-project"]
```

**Agent Skill**: Copy [skills/gwire/SKILL.md](skills/gwire/SKILL.md) into your agent's skills directory so agents call `gwire_*` tools instead of grepping build scripts or running full builds.

Available read-only tools (`12`): `gwire_list_snapshots`, `gwire_list_traces`, `gwire_hotspots`, `gwire_modules`, `gwire_why`, `gwire_blast_radius`, `gwire_explain`, `gwire_source_location`, `gwire_health`, `gwire_diff`, `gwire_trace_summary`, `gwire_cache_doctor`.

---

## CI PR Dependency Diff (No Double Worktree)

Copy [.github/examples/gwire-pr-diff.yml](.github/examples/gwire-pr-diff.yml) into `.github/workflows/gwire-diff.yml`. It caches `main`'s snapshot artifact, diffs PR HEAD via `gwire diff baseline/current-snapshot.json --ci --fail-on-regression`, upserts a single PR comment with **`Health Delta`**, and fails with exit code `2` only on hard regressions (new module cycles or new `PROJECT_AUTHORED` cross-module `EXPLICIT_DEPENDS`).

<details>
<summary>Sample <code>gwire diff --ci</code> PR comment output (<code>nowinandroid</code>: <code>demoDebug</code> vs <code>prodRelease</code>)</summary>

> Comparing `baseline (:app:assembleDemoDebug)` -> `current (:app:assembleProdRelease)`

| Metric | Added | Removed | Modified / Pairs |
| :--- | :---: | :---: | :---: |
| Modules | +1 | -1 | ~26 |
| Tasks | +974 | -618 | — |
| Task Edges | +5675 | -2425 | — |
| Module Couplings | +0 | -0 | — |

#### Blast Radius Delta (showing 10 of 27)
| Module | Impacted Modules | Impacted Tasks |
| :--- | :---: | :---: |
| `:lint` | 0 -> 10 (+10) | 0 -> 167 (+167) |
| `:core:analytics` | 13 -> 13 (0) | 120 -> 266 (+146) |
| `:core:database` | 11 -> 11 (0) | 106 -> 230 (+124) |
| `:core:datastore` | 11 -> 11 (0) | 106 -> 230 (+124) |
| `:core:navigation` | 11 -> 11 (0) | 101 -> 225 (+124) |
| `:core:network` | 11 -> 11 (0) | 106 -> 230 (+124) |
| `:core:notifications` | 11 -> 11 (0) | 106 -> 230 (+124) |
| `:core:data` | 10 -> 10 (0) | 98 -> 211 (+113) |
| `:core:designsystem` | 9 -> 9 (0) | 91 -> 193 (+102) |
| `:core:ui` | 8 -> 8 (0) | 85 -> 176 (+91) |

</details>

---

## Verified Real-World Baselines

| Project | Gradle | Result |
| :--- | :---: | :--- |
| `nowinandroid` (`:app:assembleDemoDebug`) | `9.9.2` | `665` tasks (`588` `WORK`, `77` `LIFECYCLE_ANCHOR`), `27` active / `45` evaluated modules, `2,328` edges, `0` Happens-Before violations, LiveRun CC-HIT overhead `+143 ms` (`3/3` HIT) |
| `chucker` (`:sample:assembleDebug`, mixed Groovy `.gradle` + Kotlin) | `9.9.4` | `76` tasks, `186` edges, `2` active / `4` evaluated modules, `1` `TOOL_WIRED` `EXPLICIT_DEPENDS`, `0` cycles, CA `registered=1036 / extra=21` |
| `coil` (`:coil:jvmJar`, `buildSrc` + KMP) | `9.9.3` | `16` tasks, `28` edges, `2` active / `31` evaluated modules (`1,424` KMP multiplatform configs disclosed as `UNKNOWN` scope) |
| `detekt` (`:detekt-cli:assemble`, strict Kotlin script checks) | `9.9.3` | Dry-run extraction succeeded with committed init script (flagged uncommitted `@file:Suppress` IDE workaround as incompatible) |
| `gwire` (`:gwire-cli:installDist`, self-dogfood) | `9.9.2` / `8.14.3` | Tooling API `8.14.3` verified against both Gradle `9.9.2` and `8.14.3` |

---

## Verification

```bash
./gradlew check test installDist
cd gwire-ui && pnpm run check:hygiene && pnpm run typecheck && pnpm run build
```

## License

Licensed under the [GNU General Public License v3.0](LICENSE) (`GPL-3.0-only`).

## Third-Party Licenses (`gwire-ui` Offline Bundle)

Zero runtime Node.js or external network calls. Includes MIT/ISC/BSD-licensed libraries: `react`, `react-dom`, `zustand`, `cytoscape`, `elkjs`, `@tanstack/react-virtual`, `@leeoniya/ufuzzy`, `@radix-ui/*`, `cmdk`, `react-resizable-panels`, `i18next`, `react-i18next`, `lucide-react`, `tailwindcss`.
