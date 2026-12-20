---
name: gwire
description: Use when diagnosing Gradle dependency graphs, module couplings, cycles, api exposures, build-logic wiring, slow builds, or cache misses. Prefer gwire MCP tools over grepping build scripts or running full compilations.
---

# `gwire` — Gradle Static & Live-Run Debugging Skill

`gwire` analyzes Gradle dependency graphs without modifying `build.gradle.kts` or compiling source code. All MCP tools are read-only and return bounded JSON (`mcpSchemaVersion: 1`).

## Decision Table — Which Tool to Call First

| Developer Question / Situation | Call First | Follow Up |
| :--- | :--- | :--- |
| First time in a repo / unsure what is cached | `gwire_list_snapshots` & `gwire_list_traces` | Run `gwire snapshot <root-task> -p <dir>` via shell only if empty |
| "Why is module/task X pulled into this build?" | `gwire_why(target="X")` | `gwire_source_location(fromModule, toModule)` for exact build script or `build-logic/` line |
| "What breaks/rebuilds if I edit X?" | `gwire_blast_radius(target="X")` | Compare `OBSERVED` vs `INFERRED` task counts before editing |
| "Is the module architecture healthy?" | `gwire_health(limit=20)` | Inspect `moduleCycles`, `apiExposures`, `explicitDependsSummary.projectAuthoredCount` |
| "Which tasks/modules are coupling hubs?" | `gwire_hotspots(limit=15)` | Remember `longestDependencyChain` is static hops, not wall-clock time |
| "What does task/module X do?" | `gwire_explain(target="X")` | Check `taskRole`, `pluginAttribution`, and optional `liveSpan` |
| "Did my branch or variant leak dependencies?" | `gwire_diff(baselineSnapshotId=...)` or `(baseVariant, targetVariant)` | Check `healthDelta` & `warnings` |
| "Why was the last Gradle build slow / cache missed?" | `gwire_cache_doctor(limit=15)` | Read `executionReasons` & `sampleDownstreamTasks`; call `gwire_trace_summary` for `Runtime Critical Path` |

## Rules

1. **Do NOT assume cold start = broken**: If `gwire_modules` reports no cached snapshot, run `gwire snapshot <root-task> -p <projectDir>` once (dry-run, ~3–5s warm). If other root snapshots exist, pick one via `gwire_list_snapshots` instead of re-extracting.
2. **Never run `--info` or add `--init-script` when recording live builds**: Use `gwire run <task...>` so Gradle Configuration Cache stays warm and KSP2 does not emit false-positive cache misses.
3. **Use honest terminology**:
   - Label static fan-in nodes **Coupling Hubs** (not "bottlenecks").
   - Distinguish **Longest Dependency Chain** (static hops) from **Runtime Critical Path** (wall-clock ms).
   - Never claim static `blast-radius` guarantees recompilation; up-to-date checks and build cache hits may skip tasks.
4. **Always check `truncated` and `totalCount`**: Increase `limit` (up to `100`) only when needed; do not dump full graphs into context.
