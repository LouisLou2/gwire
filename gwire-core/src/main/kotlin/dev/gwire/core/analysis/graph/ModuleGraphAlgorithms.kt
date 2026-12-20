package dev.gwire.core.analysis.graph

/**
 * Pure module-level graph algorithms (Tarjan SCC cycle detection and shortest transitive intermediate path)
 * factored out of [ModuleAnalyzer].
 */
internal object ModuleGraphAlgorithms {
    /**
     * Detects strongly connected components of size > 1 (or explicit self-loops) via Tarjan's algorithm.
     */
    fun findModuleCycles(adj: Map<String, List<String>>): List<List<String>> {
        val nodes = LinkedHashSet<String>(adj.keys)
        for (targets in adj.values) nodes.addAll(targets)
        val sortedNodes = nodes.sorted()
        var nextIndex = 0
        val indices = HashMap<String, Int>(sortedNodes.size * 2)
        val lowlink = HashMap<String, Int>(sortedNodes.size * 2)
        val onStack = HashSet<String>(sortedNodes.size * 2)
        val stack = ArrayDeque<String>()
        val cycles = ArrayList<List<String>>()

        fun strongConnect(v: String) {
            val idx = nextIndex++
            indices[v] = idx
            lowlink[v] = idx
            stack.addLast(v)
            onStack.add(v)
            for (w in adj[v].orEmpty()) {
                if (w !in indices) {
                    strongConnect(w)
                    lowlink[v] = minOf(lowlink[v]!!, lowlink[w]!!)
                } else if (w in onStack) {
                    lowlink[v] = minOf(lowlink[v]!!, indices[w]!!)
                }
            }
            if (lowlink[v] == indices[v]) {
                val component = ArrayList<String>()
                while (true) {
                    val w = stack.removeLast()
                    onStack.remove(w)
                    component.add(w)
                    if (w == v) break
                }
                if (component.size > 1 || v in adj[v].orEmpty()) {
                    cycles.add(component.sorted())
                }
            }
        }
        for (node in sortedNodes) {
            if (node !in indices) strongConnect(node)
        }
        cycles.sortWith(compareBy({ it.size }, { it.firstOrNull() ?: "" }))
        return cycles
    }

    fun findShortestIntermediatePath(
        sourceModule: String,
        targetModule: String,
        adj: Map<String, List<String>>
    ): List<String> {
        if (sourceModule == targetModule) return emptyList()
        val parent = HashMap<String, String>()
        val visited = HashSet<String>()
        val queue = ArrayDeque<String>()
        visited.add(sourceModule)
        queue.addLast(sourceModule)

        var found = false
        while (queue.isNotEmpty() && !found) {
            val current = queue.removeFirst()
            for (next in adj[current].orEmpty()) {
                if (!visited.add(next)) continue
                parent[next] = current
                if (next == targetModule) {
                    found = true
                    break
                }
                queue.addLast(next)
            }
        }
        if (!found) return emptyList()

        val intermediates = ArrayList<String>()
        var cursor = parent[targetModule]
        while (cursor != null && cursor != sourceModule) {
            intermediates.add(cursor)
            cursor = parent[cursor]
        }
        intermediates.reverse()
        return intermediates
    }
}
