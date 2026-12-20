package dev.gwire.core.analysis.graph

import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.TaskGraphSnapshot
import dev.gwire.core.model.TaskRole
import kotlinx.serialization.Serializable

@Serializable
data class CouplingHub(
    val taskPath: String,
    val module: String,
    val taskType: String,
    val fanIn: Int,
    val crossModuleFanIn: Int,
    val fanOut: Int,
    val taskRole: TaskRole = TaskRole.UNKNOWN
)

@Serializable
data class TransformBridgeProducer(
    val taskPath: String,
    val module: String,
    val taskType: String,
    val transformBridgeFanIn: Int,
    val consumerModules: List<String>
)

@Serializable
data class DependencyChain(
    val hopCount: Int,
    val tasks: List<String>
)

@Serializable
data class HotspotsReport(
    val rootProject: String,
    val topLimit: Int,
    val couplingHubs: List<CouplingHub>,
    val hiddenLifecycleAnchorHubs: Int = 0,
    val lifecycleAnchorHubs: List<CouplingHub> = emptyList(),
    val transformBridgeProducers: List<TransformBridgeProducer>,
    val longestChain: DependencyChain
)

/**
 * Pure in-memory analyzer identifying high fan-in coupling hubs (separating lifecycle anchors),
 * top TRANSFORM_BRIDGE producers, and the longest dependency chain depth.
 */
object HotspotAnalyzer {
    fun analyze(
        snapshot: TaskGraphSnapshot,
        top: Int = 10,
        includeLifecycleAnchors: Boolean = false
    ): HotspotsReport = analyze(GraphIndex.from(snapshot), top, includeLifecycleAnchors)

    fun analyze(
        index: GraphIndex,
        top: Int = 10,
        includeLifecycleAnchors: Boolean = false
    ): HotspotsReport {
        val snapshot = index.snapshot
        val limit = top.coerceAtLeast(1)
        val nodeByPath = index.nodeByPath

        val fanIn = HashMap<String, Int>()
        val crossModuleFanIn = HashMap<String, Int>()
        val fanOut = HashMap<String, Int>()
        val transformFanIn = HashMap<String, Int>()
        val transformConsumers = HashMap<String, HashSet<String>>()
        val adjSet = HashMap<String, HashSet<String>>()

        for ((from, to, type, _, _, isCrossModule) in snapshot.edges) {
            if (type == EdgeType.ORDERING_ONLY || type == EdgeType.FINALIZER) continue
            if (from == to) continue

            fanIn[to] = (fanIn[to] ?: 0) + 1
            fanOut[from] = (fanOut[from] ?: 0) + 1
            if (isCrossModule) {
                crossModuleFanIn[to] = (crossModuleFanIn[to] ?: 0) + 1
            }
            if (type == EdgeType.TRANSFORM_BRIDGE) {
                transformFanIn[to] = (transformFanIn[to] ?: 0) + 1
                transformConsumers.getOrPut(to) { HashSet() }.add(index.moduleOf(from))
            }
            if (from in nodeByPath && to in nodeByPath) {
                adjSet.getOrPut(from) { HashSet() }.add(to)
            }
        }

        val hubComparator = compareByDescending<CouplingHub> { it.fanIn }
            .thenByDescending { it.crossModuleFanIn }
            .thenBy { it.taskPath }

        val workOrUnknownHubs = ArrayList<CouplingHub>()
        val anchorHubs = ArrayList<CouplingHub>()
        snapshot.nodes.forEach { node ->
            val inDeg = fanIn[node.path] ?: 0
            if (inDeg <= 0) return@forEach
            val hub = CouplingHub(
                taskPath = node.path,
                module = node.module,
                taskType = node.taskType,
                fanIn = inDeg,
                crossModuleFanIn = crossModuleFanIn[node.path] ?: 0,
                fanOut = fanOut[node.path] ?: 0,
                taskRole = node.taskRole
            )
            if (node.taskRole == TaskRole.LIFECYCLE_ANCHOR) {
                anchorHubs.add(hub)
                if (includeLifecycleAnchors) {
                    workOrUnknownHubs.add(hub)
                }
            } else {
                workOrUnknownHubs.add(hub)
            }
        }
        workOrUnknownHubs.sortWith(hubComparator)
        anchorHubs.sortWith(hubComparator)
        val topHubs = if (workOrUnknownHubs.size <= limit) workOrUnknownHubs else workOrUnknownHubs.subList(0, limit)
        val disclosedAnchors = if (anchorHubs.size <= limit) anchorHubs else anchorHubs.subList(0, limit)

        val allBridgeProducers = ArrayList<TransformBridgeProducer>()
        for ((taskPath, count) in transformFanIn) {
            if (count <= 0) continue
            val node = nodeByPath[taskPath]
            allBridgeProducers.add(
                TransformBridgeProducer(
                    taskPath = taskPath,
                    module = node?.module ?: GraphIndex.extractModulePath(taskPath),
                    taskType = node?.taskType ?: "Unknown",
                    transformBridgeFanIn = count,
                    consumerModules = transformConsumers[taskPath]?.sorted().orEmpty()
                )
            )
        }
        allBridgeProducers.sortWith(
            compareByDescending<TransformBridgeProducer> { it.transformBridgeFanIn }
                .thenByDescending { it.consumerModules.size }
                .thenBy { it.taskPath }
        )
        val topBridgeProducers = if (allBridgeProducers.size <= limit) {
            allBridgeProducers
        } else {
            allBridgeProducers.subList(0, limit)
        }

        return HotspotsReport(
            rootProject = snapshot.rootProject,
            topLimit = limit,
            couplingHubs = topHubs,
            hiddenLifecycleAnchorHubs = if (includeLifecycleAnchors) 0 else anchorHubs.size,
            lifecycleAnchorHubs = disclosedAnchors,
            transformBridgeProducers = topBridgeProducers,
            longestChain = computeLongestChain(snapshot, adjSet)
        )
    }

    private fun computeLongestChain(
        snapshot: TaskGraphSnapshot,
        adjSet: Map<String, Set<String>>
    ): DependencyChain {
        if (snapshot.nodes.isEmpty()) {
            return DependencyChain(hopCount = 0, tasks = emptyList())
        }

        val allPaths = snapshot.nodes.map { it.path }.sorted()
        val dagInDegree = HashMap<String, Int>(allPaths.size * 2)
        for (path in allPaths) dagInDegree[path] = 0

        val sortedAdj = HashMap<String, List<String>>(adjSet.size * 2)
        for ((u, neighbors) in adjSet) {
            val sortedNeighbors = neighbors.sorted()
            sortedAdj[u] = sortedNeighbors
            for (v in sortedNeighbors) {
                dagInDegree[v] = (dagInDegree[v] ?: 0) + 1
            }
        }

        val queue = ArrayDeque<String>()
        for (path in allPaths) {
            if ((dagInDegree[path] ?: 0) == 0) queue.addLast(path)
        }

        val topoOrder = ArrayList<String>(allPaths.size)
        while (queue.isNotEmpty()) {
            val u = queue.removeFirst()
            topoOrder.add(u)
            for (v in sortedAdj[u].orEmpty()) {
                val updated = (dagInDegree[v] ?: 0) - 1
                dagInDegree[v] = updated
                if (updated == 0) queue.addLast(v)
            }
        }

        val bestDepth = HashMap<String, Int>(allPaths.size * 2)
        val nextHop = HashMap<String, String>(allPaths.size * 2)

        for (i in topoOrder.size - 1 downTo 0) {
            val u = topoOrder[i]
            var maxSubDepth = 0
            var chosenNext: String? = null
            for (v in sortedAdj[u].orEmpty()) {
                val candidateDepth = 1 + (bestDepth[v] ?: 0)
                if (candidateDepth > maxSubDepth) {
                    maxSubDepth = candidateDepth
                    chosenNext = v
                }
            }
            bestDepth[u] = maxSubDepth
            if (chosenNext != null) nextHop[u] = chosenNext
        }

        val globalMax = allPaths.maxOfOrNull { bestDepth[it] ?: 0 } ?: 0
        if (globalMax <= 0) {
            val fallbackStart = snapshot.requestedTasks.firstOrNull { it in dagInDegree } ?: allPaths.first()
            return DependencyChain(hopCount = 0, tasks = listOf(fallbackStart))
        }

        val requestedSet = snapshot.requestedTasks.toHashSet()
        var startNode = snapshot.requestedTasks.sorted().firstOrNull { (bestDepth[it] ?: 0) == globalMax }
        if (startNode == null) {
            startNode = allPaths.firstOrNull { (bestDepth[it] ?: 0) == globalMax && it !in requestedSet }
        }
        if (startNode == null) {
            startNode = allPaths.first()
        }

        val chain = ArrayList<String>(globalMax + 1)
        val visited = HashSet<String>()
        var current: String? = startNode
        while (current != null && visited.add(current)) {
            chain.add(current)
            current = nextHop[current]
        }

        return DependencyChain(hopCount = (chain.size - 1).coerceAtLeast(0), tasks = chain)
    }
}
