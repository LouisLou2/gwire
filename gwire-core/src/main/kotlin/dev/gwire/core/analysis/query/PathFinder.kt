package dev.gwire.core.analysis.query

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.TaskGraphSnapshot
import java.util.PriorityQueue

/**
 * Pure in-memory path analyzer answering why a task or module is wired from roots or another node.
 */
object PathFinder {
    private const val MAX_EXPANSIONS = 20_000

    fun findPaths(
        snapshot: TaskGraphSnapshot,
        targetTask: String,
        all: Boolean = false,
        maxPaths: Int = 5
    ): WhyResult = findPaths(GraphIndex.from(snapshot), targetTask, all, maxPaths)

    fun findPaths(
        index: GraphIndex,
        targetTask: String,
        all: Boolean = false,
        maxPaths: Int = 5
    ): WhyResult {
        if (targetTask !in index.nodeByPath) {
            return WhyResult(
                targetTask = targetTask,
                targetExists = false,
                isRequestedRoot = false,
                paths = emptyList(),
                suggestions = index.suggestTasks(targetTask)
            )
        }

        val distToTarget = computeDistancesToTargets(setOf(targetTask), index.incomingCausalEdges)
        val roots = resolveStartRoots(index)
        val limit = if (all) maxPaths.coerceAtLeast(1) else 1
        val rawPaths = findShortestSimplePaths(roots, setOf(targetTask), index.outgoingCausalEdges, distToTarget, limit)
        val attributed = attributePaths(rawPaths, index)

        return WhyResult(
            targetTask = targetTask,
            targetExists = true,
            isRequestedRoot = targetTask in index.requestedTaskSet,
            paths = attributed,
            modulePaths = attributed.map { projectModulePath(it, index) }
        )
    }

    fun findPathBetween(
        snapshot: TaskGraphSnapshot,
        from: String?,
        to: String,
        all: Boolean = false,
        maxPaths: Int = 5
    ): PathQueryResult = findPathBetween(GraphIndex.from(snapshot), from, to, all, maxPaths)

    fun findPathBetween(
        index: GraphIndex,
        from: String?,
        to: String,
        all: Boolean = false,
        maxPaths: Int = 5
    ): PathQueryResult {
        val normalizedFrom = from?.trim()?.takeIf { it.isNotEmpty() }
        val (fromKind, fromTasks, fromSuggestions) = if (normalizedFrom == null) {
            Triple(PathEndpointKind.ROOTS, resolveStartRoots(index), emptyList())
        } else {
            resolveEndpoint(normalizedFrom, index)
        }

        val (toKind, toTasks, toSuggestions) = resolveEndpoint(to.trim(), index)
        val fromExists = fromKind != PathEndpointKind.UNKNOWN
        val toExists = toKind != PathEndpointKind.UNKNOWN

        if (!fromExists || !toExists) {
            return PathQueryResult(
                from = normalizedFrom,
                to = to,
                fromKind = fromKind,
                toKind = toKind,
                fromExists = fromExists,
                toExists = toExists,
                paths = emptyList(),
                fromSuggestions = fromSuggestions,
                toSuggestions = toSuggestions
            )
        }

        val targetSet = toTasks.toHashSet()
        val distToTargets = computeDistancesToTargets(targetSet, index.incomingCausalEdges)
        val limit = if (all) maxPaths.coerceAtLeast(1) else 1
        val rawPaths = findShortestSimplePaths(fromTasks, targetSet, index.outgoingCausalEdges, distToTargets, limit)
        val attributed = attributePaths(rawPaths, index)

        return PathQueryResult(
            from = normalizedFrom,
            to = to,
            fromKind = fromKind,
            toKind = toKind,
            fromExists = true,
            toExists = true,
            paths = attributed,
            modulePaths = attributed.map { projectModulePath(it, index) }
        )
    }

    fun projectModulePath(steps: List<PathStep>, index: GraphIndex): ProjectedModulePath {
        if (steps.isEmpty()) return ProjectedModulePath(emptyList(), emptyList())
        val modules = ArrayList<String>()
        val hops = ArrayList<ModuleHop>()
        modules.add(index.moduleOf(steps.first().edge.from))

        for ((edge, _, primaryConfigs, secondaryConfigs) in steps) {
            val fromMod = index.moduleOf(edge.from)
            val toMod = index.moduleOf(edge.to)
            if (fromMod == toMod) continue
            if (modules.lastOrNull() != fromMod) modules.add(fromMod)
            if (modules.lastOrNull() != toMod) modules.add(toMod)
            hops.add(
                ModuleHop(
                    fromModule = fromMod,
                    toModule = toMod,
                    edgeType = edge.type,
                    provenance = edge.provenance,
                    primaryConfigs = primaryConfigs,
                    secondaryConfigs = secondaryConfigs
                )
            )
        }
        return ProjectedModulePath(modules = modules, hops = hops)
    }

    private fun attributePaths(rawPaths: List<List<GraphEdge>>, index: GraphIndex): List<List<PathStep>> =
        rawPaths.map { rawPath -> rawPath.map { edge -> index.attributeEdge(edge) } }

    private fun resolveEndpoint(
        target: String,
        index: GraphIndex
    ): Triple<PathEndpointKind, List<String>, List<String>> {
        if (target in index.nodeByPath) return Triple(PathEndpointKind.TASK, listOf(target), emptyList())
        val moduleTasks = index.tasksByModule[target]
        if (moduleTasks != null) return Triple(PathEndpointKind.MODULE, moduleTasks, emptyList())
        return Triple(PathEndpointKind.UNKNOWN, emptyList(), index.suggestEndpoints(target))
    }

    private fun resolveStartRoots(index: GraphIndex): List<String> {
        val explicitRoots = ArrayList<String>()
        for (task in index.snapshot.requestedTasks) {
            if (task in index.nodeByPath && task !in explicitRoots) explicitRoots.add(task)
        }
        if (explicitRoots.isNotEmpty()) return explicitRoots

        val zeroInDegree = ArrayList<String>()
        for ((path, _, _, inDegree) in index.snapshot.nodes) {
            if (inDegree == 0) zeroInDegree.add(path)
        }
        zeroInDegree.sort()
        return zeroInDegree
    }

    private fun computeDistancesToTargets(
        targetTasks: Set<String>,
        incoming: Map<String, List<GraphEdge>>
    ): Map<String, Int> {
        val dist = HashMap<String, Int>()
        val queue = ArrayDeque<String>()
        for (target in targetTasks.sorted()) {
            dist[target] = 0
            queue.addLast(target)
        }
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val nextDist = (dist[current] ?: 0) + 1
            for ((from) in incoming[current] ?: continue) {
                if (from !in dist) {
                    dist[from] = nextDist
                    queue.addLast(from)
                }
            }
        }
        return dist
    }

    private data class SearchState(
        val node: String,
        val edges: List<GraphEdge>,
        val visited: Set<String>,
        val estimatedTotalCost: Int
    ) : Comparable<SearchState> {
        override fun compareTo(other: SearchState): Int {
            val cmp = estimatedTotalCost.compareTo(other.estimatedTotalCost)
            return if (cmp != 0) cmp else edges.size.compareTo(other.edges.size)
        }
    }

    private fun findShortestSimplePaths(
        roots: List<String>,
        targetTasks: Set<String>,
        outgoing: Map<String, List<GraphEdge>>,
        distToTarget: Map<String, Int>,
        limit: Int
    ): List<List<GraphEdge>> {
        val queue = PriorityQueue<SearchState>()
        for (root in roots) {
            if (root in targetTasks) continue
            val h = distToTarget[root] ?: continue
            queue.add(SearchState(root, emptyList(), setOf(root), h))
        }

        val results = ArrayList<List<GraphEdge>>()
        var expansions = 0
        while (queue.isNotEmpty() && results.size < limit && expansions < MAX_EXPANSIONS) {
            val state = queue.poll()
            expansions++
            if (state.node in targetTasks) {
                results.add(state.edges)
                continue
            }
            for (edge in outgoing[state.node] ?: continue) {
                val nextNode = edge.to
                if (nextNode in state.visited) continue
                val h = distToTarget[nextNode] ?: continue
                val newEdges = ArrayList<GraphEdge>(state.edges.size + 1).apply {
                    addAll(state.edges)
                    add(edge)
                }
                val newVisited = HashSet<String>(state.visited.size + 1).apply {
                    addAll(state.visited)
                    add(nextNode)
                }
                queue.add(SearchState(nextNode, newEdges, newVisited, newEdges.size + h))
            }
        }
        return results
    }
}
