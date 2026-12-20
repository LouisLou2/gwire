import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ProjectDependency
import java.io.File
import java.time.Instant
import java.util.Base64
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

data class GwireEdgeRecord(
    val from: String,
    val to: String,
    val type: String,
    val provenance: String,
    val configName: String?,
    val isCrossModule: Boolean
)

// Compatible across Gradle 8.x (getDependencyProject) and Gradle 9.x (getPath).
fun gwireResolveProjectDependencyPath(dep: ProjectDependency): String? {
    return try {
        val pathMethod = dep.javaClass.methods.firstOrNull {
            it.name == "getPath" && it.parameterCount == 0
        }
        if (pathMethod != null) {
            pathMethod.invoke(dep) as? String
        } else {
            val projMethod = dep.javaClass.methods.firstOrNull {
                it.name == "getDependencyProject" && it.parameterCount == 0
            }
            val proj = projMethod?.invoke(dep) as? Project
            proj?.path
        }
    } catch (_: Throwable) {
        null
    }
}

fun gwireExtractConfigVariant(configName: String): Pair<String, String>? {
    return when {
        configName == "compileClasspath" -> "" to "compile"
        configName == "runtimeClasspath" -> "" to "runtime"
        configName == "testCompileClasspath" -> "test" to "compile"
        configName == "testRuntimeClasspath" -> "test" to "runtime"
        configName.endsWith("CompileClasspath") ->
            configName.removeSuffix("CompileClasspath") to "compile"
        configName.endsWith("RuntimeClasspath") ->
            configName.removeSuffix("RuntimeClasspath") to "runtime"
        else -> null
    }
}

fun gwireProducerVariantMatchesConsumerVariant(producerName: String, consumerVariantLower: String): Boolean {
    val pLower = producerName.lowercase()
    val hasDebug = pLower.contains("debug")
    val hasRelease = pLower.contains("release")
    val hasBenchmark = pLower.contains("benchmark")
    val hasAndroidTest = pLower.contains("androidtest")
    val hasUnitTest = pLower.contains("unittest")

    if (consumerVariantLower.isEmpty()) {
        return !hasDebug && !hasRelease && !hasBenchmark && !hasAndroidTest && !hasUnitTest
    }
    if (consumerVariantLower == "test") {
        return !hasRelease && !hasAndroidTest
    }
    if (hasRelease && !consumerVariantLower.contains("release")) return false
    if (hasDebug && !consumerVariantLower.contains("debug")) return false
    if (hasBenchmark && !consumerVariantLower.contains("benchmark")) return false
    if (hasAndroidTest && !consumerVariantLower.contains("androidtest")) return false
    if (hasUnitTest && !consumerVariantLower.contains("unittest")) return false

    val capVariant = consumerVariantLower.replaceFirstChar { it.uppercase() }
    if ((hasDebug || hasRelease || hasBenchmark) &&
        !producerName.contains(capVariant) &&
        !pLower.endsWith("debug") &&
        !pLower.endsWith("release")
    ) {
        return false
    }
    return true
}

/**
 * AGP createFullJar* / bundleLibRuntimeToJar* are runtime jars consumed by packaging/dex/ASM tasks,
 * whereas compile tasks consume bundleLibCompileToJar*; pure-JVM jar feeds both compile and runtime.
 */
fun gwireProducerAllowsClasspathKind(producerTaskName: String, classpathKind: String): Boolean {
    val lower = producerTaskName.lowercase()
    if (lower.startsWith("createfulljar") || lower.startsWith("bundlelibruntimetojar")) {
        return classpathKind == "runtime"
    }
    if (lower.startsWith("bundlelibcompiletojar")) {
        return classpathKind == "compile"
    }
    return true
}

fun gwireIsCompileLikeConsumer(taskName: String): Boolean {
    val lower = taskName.lowercase()
    if ("resource" in lower || "asset" in lower || "manifest" in lower || "artprofile" in lower) {
        return false
    }
    return (lower.startsWith("compile") &&
        (lower.endsWith("kotlin") || lower.endsWith("java") || lower.endsWith("javawithjavac"))) ||
        lower.startsWith("ksp") ||
        lower.startsWith("kapt") ||
        lower.startsWith("hiltjavacompile")
}

fun gwireIsRuntimeLikeConsumer(taskName: String): Boolean {
    val lower = taskName.lowercase()
    if ("resource" in lower && "javaresource" !in lower) {
        return false
    }
    return lower.startsWith("dexbuilder") ||
        lower.startsWith("mergeprojectdex") ||
        lower.startsWith("mergelibdex") ||
        (lower.startsWith("merge") && "javaresource" in lower) ||
        (lower.startsWith("package") && "resource" !in lower) ||
        (lower.startsWith("transform") && "classeswithasm" in lower) ||
        lower.startsWith("bundlelibruntimetojar") ||
        lower.startsWith("hiltaggregatedeps") ||
        lower.startsWith("hiltsync") ||
        lower in setOf("installdist", "disttar", "distzip", "test")
}

fun gwireEscapeJson(value: String): String {
    val sb = StringBuilder(value.length + 8)
    for (ch in value) {
        when (ch) {
            '\\' -> sb.append("\\\\")
            '"' -> sb.append("\\\"")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (ch.code < 0x20) {
                sb.append(String.format("\\u%04x", ch.code))
            } else {
                sb.append(ch)
            }
        }
    }
    return sb.toString()
}

fun gwireAppendJsonString(sb: StringBuilder, value: String) {
    sb.append('"').append(gwireEscapeJson(value)).append('"')
}

// NOTE: Law 3 — Filter Composite Builds so included builds (e.g. build-logic)
// do not overwrite or pollute the root project's snapshot.
if (gradle.parent == null) {
    val gwireRealizedByProject = ConcurrentHashMap<String, MutableSet<String>>()
    val gwireRegisteredByProject = ConcurrentHashMap<String, Int>()
    val gwireRealizedBeforeGraphByProject = ConcurrentHashMap<String, Int>()

    gradle.beforeProject {
        val set = gwireRealizedByProject.getOrPut(project.path) {
            Collections.synchronizedSet(LinkedHashSet())
        }
        project.tasks.configureEach {
            set.add(path)
        }
    }

    gradle.projectsEvaluated {
        rootProject.allprojects.forEach { proj ->
            gwireRegisteredByProject[proj.path] = proj.tasks.names.size
            gwireRealizedBeforeGraphByProject[proj.path] = gwireRealizedByProject[proj.path]?.size ?: 0
        }
    }

    gradle.taskGraph.whenReady {
        val realizedAtWhenReadyStart = LinkedHashMap<String, Int>()
        for ((modPath, set) in gwireRealizedByProject) {
            realizedAtWhenReadyStart[modPath] = set.size
        }

        val outputPath = System.getProperty("gwire.output")
        if (outputPath.isNullOrBlank()) return@whenReady
        val extractorVersion = System.getProperty("gwire.extractorVersion")
            ?.takeIf { it.isNotBlank() }
            ?: "2.0.0"
        val rawFlags = System.getProperty("gwire.flags") ?: ""
        val flags = if (rawFlags.isBlank()) {
            emptyList()
        } else {
            rawFlags.split(',')
                .filter { it.isNotEmpty() }
                .map { String(Base64.getDecoder().decode(it), Charsets.UTF_8) }
        }

        val modulePlugins = HashMap<String, List<String>>()
        val moduleEdgesSet = LinkedHashSet<Triple<String, String, String>>()

        // NOTE: Law 1 — NEVER resolve configurations (.files / .buildDependencies).
        // Only inspect in-memory ProjectDependency declarations via cfg.allDependencies.
        for (proj in gradle.rootProject.allprojects) {
            val pluginClasses = ArrayList<String>()
            for (plugin in proj.plugins) {
                pluginClasses.add(plugin.javaClass.name)
            }
            modulePlugins[proj.path] = pluginClasses.distinct().sorted()

            for (cfg in proj.configurations.toList()) {
                val projectDeps = cfg.allDependencies.withType(ProjectDependency::class.java)
                for (dep in projectDeps) {
                    val targetPath = gwireResolveProjectDependencyPath(dep) ?: continue
                    if (targetPath != proj.path) {
                        moduleEdgesSet.add(Triple(proj.path, targetPath, cfg.name))
                    }
                }
            }
        }

        val graphTasks = this.allTasks
        val graphTaskPaths = HashSet<String>(graphTasks.size * 2)
        val neededByProject = HashMap<String, Int>()
        for (task in graphTasks) {
            graphTaskPaths.add(task.path)
            val mod = task.project.path
            neededByProject[mod] = (neededByProject[mod] ?: 0) + 1
        }

        val allAvoidanceModules = (
            gwireRegisteredByProject.keys +
                realizedAtWhenReadyStart.keys +
                neededByProject.keys
            ).toSortedSet()

        val edgesSet = LinkedHashSet<GwireEdgeRecord>()
        val orderingTargets = HashSet<String>()
        val finalizerTargets = HashSet<String>()
        val taskRolesByPath = HashMap<String, String>(graphTasks.size * 2)

        for (task in graphTasks) {
            val taskModule = task.project.path
            // Probe actions strictly on scheduled graph tasks; verified zero extra realizations in Phase A-1.
            val isEmptyActions = try {
                task.actions.isEmpty()
            } catch (_: Throwable) {
                false
            }
            taskRolesByPath[task.path] = if (isEmptyActions) "LIFECYCLE_ANCHOR" else "WORK"

            val inputArtifactDeps = HashSet<String>()
            try {
                for (dep in task.inputs.files.buildDependencies.getDependencies(task)) {
                    if (dep.path in graphTaskPaths && dep.path != task.path) {
                        inputArtifactDeps.add(dep.path)
                    }
                }
            } catch (_: Throwable) {
                // Defensive guard for custom task inputs that fail dry-run dependency query.
            }

            // Inspect raw Configuration objects passed directly to task.dependsOn (DECLARED provenance).
            val declaredConfigByTargetProject = HashMap<String, String>()
            for (item in task.dependsOn) {
                if (item is Configuration) {
                    val projDeps = item.allDependencies.withType(ProjectDependency::class.java)
                    for (dep in projDeps) {
                        val targetProjectPath = gwireResolveProjectDependencyPath(dep) ?: continue
                        declaredConfigByTargetProject.putIfAbsent(targetProjectPath, item.name)
                    }
                }
            }

            val graphDeps = try {
                this.getDependencies(task)
            } catch (_: Throwable) {
                emptySet<Task>()
            }

            for (dep in graphDeps) {
                if (dep.path !in graphTaskPaths || dep.path == task.path) continue
                val depModule = dep.project.path
                val isCrossModule = taskModule != depModule
                val declaredCfg = if (dep.path !in inputArtifactDeps) {
                    declaredConfigByTargetProject[depModule]
                } else {
                    null
                }

                if (declaredCfg != null) {
                    edgesSet.add(
                        GwireEdgeRecord(
                            from = task.path,
                            to = dep.path,
                            type = "EXPLICIT_DEPENDS",
                            provenance = "DECLARED",
                            configName = declaredCfg,
                            isCrossModule = isCrossModule
                        )
                    )
                } else if (dep.path in inputArtifactDeps) {
                    edgesSet.add(
                        GwireEdgeRecord(
                            from = task.path,
                            to = dep.path,
                            type = "ARTIFACT_BRIDGE",
                            provenance = "OBSERVED",
                            configName = null,
                            isCrossModule = isCrossModule
                        )
                    )
                } else {
                    edgesSet.add(
                        GwireEdgeRecord(
                            from = task.path,
                            to = dep.path,
                            type = "EXPLICIT_DEPENDS",
                            provenance = "OBSERVED",
                            configName = null,
                            isCrossModule = isCrossModule
                        )
                    )
                }
            }

            try {
                for (ord in task.mustRunAfter.getDependencies(task)) {
                    if (ord.path in graphTaskPaths && ord.path != task.path) {
                        edgesSet.add(
                            GwireEdgeRecord(
                                from = task.path,
                                to = ord.path,
                                type = "ORDERING_ONLY",
                                provenance = "OBSERVED",
                                configName = null,
                                isCrossModule = taskModule != ord.project.path
                            )
                        )
                        orderingTargets.add(ord.path)
                    }
                }
            } catch (_: Throwable) {}

            try {
                for (ord in task.shouldRunAfter.getDependencies(task)) {
                    if (ord.path in graphTaskPaths && ord.path != task.path) {
                        edgesSet.add(
                            GwireEdgeRecord(
                                from = task.path,
                                to = ord.path,
                                type = "ORDERING_ONLY",
                                provenance = "OBSERVED",
                                configName = null,
                                isCrossModule = taskModule != ord.project.path
                            )
                        )
                        orderingTargets.add(ord.path)
                    }
                }
            } catch (_: Throwable) {}

            try {
                for (fin in task.finalizedBy.getDependencies(task)) {
                    if (fin.path in graphTaskPaths && fin.path != task.path) {
                        edgesSet.add(
                            GwireEdgeRecord(
                                from = task.path,
                                to = fin.path,
                                type = "FINALIZER",
                                provenance = "OBSERVED",
                                configName = null,
                                isCrossModule = taskModule != fin.project.path
                            )
                        )
                        finalizerTargets.add(fin.path)
                    }
                }
            } catch (_: Throwable) {}
        }

        // Resolve requested task names into full task paths.
        val rawRequested = gradle.startParameter.taskNames.toList()
        val requestedTaskPaths = LinkedHashSet<String>()
        for (req in rawRequested) {
            if (req in graphTaskPaths) {
                requestedTaskPaths.add(req)
            } else {
                val rootCandidate = if (req.startsWith(":")) req else ":$req"
                if (rootCandidate in graphTaskPaths) {
                    requestedTaskPaths.add(rootCandidate)
                } else {
                    for (path in graphTaskPaths) {
                        if (path.endsWith(":$req")) {
                            requestedTaskPaths.add(path)
                        }
                    }
                }
            }
        }

        // NOTE: Law 4 — Reconnect Gradle 9 TransformStepNode dangling producers
        // via variant-aligned ProjectDependency bridges (TRANSFORM_BRIDGE + INFERRED).
        val initialInDegree = HashMap<String, Int>()
        val existingDependencyPairs = HashSet<Pair<String, String>>()
        for (edge in edgesSet) {
            if (edge.type != "ORDERING_ONLY" && edge.type != "FINALIZER") {
                initialInDegree[edge.to] = (initialInDegree[edge.to] ?: 0) + 1
                existingDependencyPairs.add(edge.from to edge.to)
            }
        }

        val danglingProducers = ArrayList<Task>()
        for (task in graphTasks) {
            val inDeg = initialInDegree[task.path] ?: 0
            if (inDeg == 0 &&
                task.path !in requestedTaskPaths &&
                task.path !in finalizerTargets &&
                task.path !in orderingTargets
            ) {
                danglingProducers.add(task)
            }
        }

        if (danglingProducers.isNotEmpty()) {
            val tasksByModule = HashMap<String, ArrayList<Task>>()
            for (task in graphTasks) {
                tasksByModule.getOrPut(task.project.path) { ArrayList() }.add(task)
            }

            val moduleEdgesByTarget = HashMap<String, ArrayList<Pair<String, String>>>()
            for ((fromMod, toMod, cfgName) in moduleEdgesSet) {
                moduleEdgesByTarget.getOrPut(toMod) { ArrayList() }.add(fromMod to cfgName)
            }

            for (producer in danglingProducers) {
                val producerModule = producer.project.path
                val inboundModuleEdges = moduleEdgesByTarget[producerModule] ?: continue
                for ((consumerModule, cfgName) in inboundModuleEdges) {
                    val parsedCfg = gwireExtractConfigVariant(cfgName) ?: continue
                    val (variantPrefix, classpathKind) = parsedCfg
                    if (!gwireProducerAllowsClasspathKind(producer.name, classpathKind)) continue
                    val variantLower = variantPrefix.lowercase()
                    if (!gwireProducerVariantMatchesConsumerVariant(producer.name, variantLower)) continue

                    val consumerTasks = tasksByModule[consumerModule] ?: continue
                    for (consumer in consumerTasks) {
                        val consumerLower = consumer.name.lowercase()
                        if (variantLower.isNotEmpty() && !consumerLower.contains(variantLower)) continue
                        if (variantLower.isEmpty() && (consumerLower.contains("test") || consumerLower.contains("debug") || consumerLower.contains("release"))) {
                            continue
                        }

                        val matchesRole = when (classpathKind) {
                            "compile" -> gwireIsCompileLikeConsumer(consumer.name)
                            "runtime" -> gwireIsRuntimeLikeConsumer(consumer.name)
                            else -> false
                        }
                        if (!matchesRole) continue
                        if ((consumer.path to producer.path) in existingDependencyPairs) continue

                        edgesSet.add(
                            GwireEdgeRecord(
                                from = consumer.path,
                                to = producer.path,
                                type = "TRANSFORM_BRIDGE",
                                provenance = "INFERRED",
                                configName = cfgName,
                                isCrossModule = true
                            )
                        )
                        existingDependencyPairs.add(consumer.path to producer.path)
                    }
                }
            }
        }

        // Compute final degrees excluding ORDERING_ONLY and FINALIZER.
        val inDegrees = HashMap<String, Int>()
        val outDegrees = HashMap<String, Int>()
        for (edge in edgesSet) {
            if (edge.type != "ORDERING_ONLY" && edge.type != "FINALIZER") {
                outDegrees[edge.from] = (outDegrees[edge.from] ?: 0) + 1
                inDegrees[edge.to] = (inDegrees[edge.to] ?: 0) + 1
            }
        }

        val sortedNodes = graphTasks.sortedBy { it.path }
        val sortedEdges = edgesSet.sortedWith(
            compareBy({ it.from }, { it.to }, { it.type }, { it.configName ?: "" })
        )
        val sortedModuleEdges = moduleEdgesSet.sortedWith(
            compareBy({ it.first }, { it.second }, { it.third })
        )
        val sortedModulePluginKeys = modulePlugins.keys.sorted()

        val totalReg = allAvoidanceModules.sumOf { gwireRegisteredByProject[it] ?: 0 }
        val totalBeforeGraph = allAvoidanceModules.sumOf { gwireRealizedBeforeGraphByProject[it] ?: 0 }
        val totalAtWhenReady = allAvoidanceModules.sumOf { realizedAtWhenReadyStart[it] ?: 0 }
        val totalNeeded = allAvoidanceModules.sumOf { neededByProject[it] ?: 0 }
        val totalExtra = allAvoidanceModules.sumOf { mod ->
            val atReady = realizedAtWhenReadyStart[mod] ?: 0
            val needed = neededByProject[mod] ?: 0
            (atReady - needed).coerceAtLeast(0)
        }

        val json = StringBuilder(65536)
        json.append("{\n")
        json.append("  \"schemaVersion\": 1,\n")
        json.append("  \"generatedAt\": "); gwireAppendJsonString(json, Instant.now().toString()); json.append(",\n")
        json.append("  \"collector\": {\n")
        json.append("    \"gradleVersion\": "); gwireAppendJsonString(json, gradle.gradleVersion); json.append(",\n")
        json.append("    \"extractorVersion\": "); gwireAppendJsonString(json, extractorVersion); json.append(",\n")
        json.append("    \"hooksFired\": true,\n")
        json.append("    \"flags\": [")
        flags.forEachIndexed { idx, flag ->
            if (idx > 0) json.append(", ")
            gwireAppendJsonString(json, flag)
        }
        json.append("]\n")
        json.append("  },\n")
        json.append("  \"rootProject\": "); gwireAppendJsonString(json, gradle.rootProject.name); json.append(",\n")
        json.append("  \"requestedTasks\": [")
        val requestedToSerialize = if (requestedTaskPaths.isNotEmpty()) requestedTaskPaths.toList() else rawRequested
        requestedToSerialize.forEachIndexed { idx, taskPath ->
            if (idx > 0) json.append(", ")
            gwireAppendJsonString(json, taskPath)
        }
        json.append("],\n")

        json.append("  \"modulePlugins\": {")
        if (sortedModulePluginKeys.isNotEmpty()) json.append('\n')
        sortedModulePluginKeys.forEachIndexed { modIdx, modPath ->
            json.append("    "); gwireAppendJsonString(json, modPath); json.append(": [")
            val plugins = modulePlugins[modPath].orEmpty()
            plugins.forEachIndexed { pIdx, pluginName ->
                if (pIdx > 0) json.append(", ")
                gwireAppendJsonString(json, pluginName)
            }
            json.append(']')
            if (modIdx < sortedModulePluginKeys.lastIndex) json.append(',')
            json.append('\n')
        }
        json.append(if (sortedModulePluginKeys.isNotEmpty()) "  },\n" else "},\n")

        json.append("  \"moduleEdges\": [")
        if (sortedModuleEdges.isNotEmpty()) json.append('\n')
        sortedModuleEdges.forEachIndexed { idx, (fromMod, toMod, cfg) ->
            json.append("    {\"fromModule\": "); gwireAppendJsonString(json, fromMod)
            json.append(", \"toModule\": "); gwireAppendJsonString(json, toMod)
            json.append(", \"configName\": "); gwireAppendJsonString(json, cfg); json.append('}')
            if (idx < sortedModuleEdges.lastIndex) json.append(',')
            json.append('\n')
        }
        json.append(if (sortedModuleEdges.isNotEmpty()) "  ],\n" else "],\n")

        json.append("  \"nodes\": [")
        if (sortedNodes.isNotEmpty()) json.append('\n')
        sortedNodes.forEachIndexed { idx, task ->
            val taskType = task.javaClass.name.removeSuffix("_Decorated")
            val taskRole = taskRolesByPath[task.path] ?: "UNKNOWN"
            json.append("    {\"path\": "); gwireAppendJsonString(json, task.path)
            json.append(", \"module\": "); gwireAppendJsonString(json, task.project.path)
            json.append(", \"taskType\": "); gwireAppendJsonString(json, taskType)
            json.append(", \"inDegree\": ").append(inDegrees[task.path] ?: 0)
            json.append(", \"outDegree\": ").append(outDegrees[task.path] ?: 0)
            json.append(", \"taskRole\": "); gwireAppendJsonString(json, taskRole)
            json.append('}')
            if (idx < sortedNodes.lastIndex) json.append(',')
            json.append('\n')
        }
        json.append(if (sortedNodes.isNotEmpty()) "  ],\n" else "],\n")

        json.append("  \"edges\": [")
        if (sortedEdges.isNotEmpty()) json.append('\n')
        sortedEdges.forEachIndexed { idx, edge ->
            json.append("    {\"from\": "); gwireAppendJsonString(json, edge.from)
            json.append(", \"to\": "); gwireAppendJsonString(json, edge.to)
            json.append(", \"type\": "); gwireAppendJsonString(json, edge.type)
            json.append(", \"provenance\": "); gwireAppendJsonString(json, edge.provenance)
            if (edge.configName != null) {
                json.append(", \"configName\": "); gwireAppendJsonString(json, edge.configName)
            }
            json.append(", \"isCrossModule\": ").append(edge.isCrossModule)
            json.append('}')
            if (idx < sortedEdges.lastIndex) json.append(',')
            json.append('\n')
        }
        json.append(if (sortedEdges.isNotEmpty()) "  ],\n" else "],\n")

        json.append("  \"configurationAvoidance\": {\n")
        json.append("    \"totalModules\": ${allAvoidanceModules.size},\n")
        json.append("    \"registeredTasks\": $totalReg,\n")
        json.append("    \"realizedBeforeGraph\": $totalBeforeGraph,\n")
        json.append("    \"realizedAtWhenReady\": $totalAtWhenReady,\n")
        json.append("    \"neededInGraph\": $totalNeeded,\n")
        json.append("    \"extraDuringGraphCalc\": $totalExtra,\n")
        json.append("    \"modules\": [")
        if (allAvoidanceModules.isNotEmpty()) json.append('\n')
        val sortedAvoidMods = allAvoidanceModules.toList()
        sortedAvoidMods.forEachIndexed { idx, mod ->
            val reg = gwireRegisteredByProject[mod] ?: 0
            val before = gwireRealizedBeforeGraphByProject[mod] ?: 0
            val ready = realizedAtWhenReadyStart[mod] ?: 0
            val needed = neededByProject[mod] ?: 0
            val extra = (ready - needed).coerceAtLeast(0)
            json.append("      {\"module\": "); gwireAppendJsonString(json, mod)
            json.append(", \"registeredTasks\": ").append(reg)
            json.append(", \"realizedBeforeGraph\": ").append(before)
            json.append(", \"realizedAtWhenReady\": ").append(ready)
            json.append(", \"neededInGraph\": ").append(needed)
            json.append(", \"extraDuringGraphCalc\": ").append(extra)
            json.append('}')
            if (idx < sortedAvoidMods.lastIndex) json.append(',')
            json.append('\n')
        }
        json.append(if (allAvoidanceModules.isNotEmpty()) "    ]\n" else "]\n")
        json.append("  }\n")
        json.append("}\n")

        val outFile = File(outputPath)
        outFile.parentFile?.mkdirs()
        outFile.writeText(json.toString(), Charsets.UTF_8)
    }
}
