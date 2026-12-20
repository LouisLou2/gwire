import type cytoscape from "cytoscape";
import { blastModuleEdgeId, focusEdgeId, moduleOfTaskPath } from "@/lib/entityIds";
import {
  BLAST_GRANULARITIES,
  CY_EDGE_KINDS,
  GRAPH_VIEW_LEVELS,
  type BlastGranularity,
  type BlastRadiusResult,
  type GraphNode,
  type HighlightOverlay,
  type UiSnapshotPayload
} from "@/types";
import { CY_CLASSES, CY_DATA_KEYS } from "../theme/cyClasses";
import {
  computeEdgeWidth,
  makeGraphEdgeElement,
  makeModuleNodeElement,
  makeTaskNodeElement,
  type BuiltTabGraph
} from "./graphAssembly";
import { stripModulePrefix, truncateLabel } from "./graphHelpers";
import { mapTaskModules } from "./whyPathGraphBuilder";

export function buildBlastRadiusGraph(
  payload: UiSnapshotPayload,
  result: BlastRadiusResult,
  granularity: BlastGranularity,
  fontScale: number
): BuiltTabGraph {
  if (granularity === BLAST_GRANULARITIES.MODULE && result.moduleGraph) {
    const renderedNodeIds = new Set<string>();
    const elements: cytoscape.ElementDefinition[] = [];
    for (const node of result.moduleGraph.nodes) {
      renderedNodeIds.add(node.module);
      const label = `${node.module === ":" ? "(root)" : truncateLabel(node.module, 24)} (${node.impactedTaskCount})`;
      elements.push(
        makeModuleNodeElement({
          modulePath: node.module,
          label,
          fontScale,
          badgeCount: node.isSeed ? 1 : 0,
          classes: node.isSeed ? CY_CLASSES.ENDPOINT_ORIGIN : CY_CLASSES.BLAST_HL,
          hoverCard: {
            shortName: node.module,
            badge: node.isSeed ? "ORIGIN MODULE" : "IMPACTED MODULE",
            fullPath: "Double-click to open module tasks",
            metrics: [
              { label: "Impacted", value: `${node.impactedTaskCount} / ${node.totalModuleTasks}` },
              { label: "Observed", value: node.observedTaskCount },
              { label: "Inferred", value: node.inferredTaskCount }
            ]
          }
        })
      );
    }
    for (const edge of result.moduleGraph.edges) {
      elements.push(
        makeGraphEdgeElement({
          id: blastModuleEdgeId(edge.fromModule, edge.toModule),
          kind: CY_EDGE_KINDS.MODULE,
          source: edge.fromModule,
          target: edge.toModule,
          edgeWidth: computeEdgeWidth(edge.taskEdgeCount, 3.8, 1.5),
          showEdgeLabel: true,
          edgeLabel: `${edge.taskEdgeCount}`,
          classes: CY_CLASSES.BLAST_HL,
          hoverCard: {
            shortName: `${edge.fromModule} -> ${edge.toModule}`,
            badge: "IMPACT EDGE",
            fullPath: edge.primaryConfigs.join(", ") || "-",
            metrics: [{ label: "Task Edges", value: edge.taskEdgeCount }]
          }
        })
      );
    }
    return {
      elements,
      renderedNodeIds,
      metrics: {
        level: GRAPH_VIEW_LEVELS.FOCUS,
        internalNodes: renderedNodeIds.size,
        externalStubs: 0,
        externalTasks: 0,
        edges: result.moduleGraph.edges.length,
        hiddenTransitiveEdges: 0
      }
    };
  }

  const nodeByPath = new Map<string, GraphNode>(payload.snapshot.nodes.map((n) => [n.path, n]));
  const bridgeMap = new Map(
    payload.taskEdgeBridges.map((b) => [`${b.from}->${b.to}::${b.type}`, b])
  );
  const seedSet = new Set(result.seedTasks);
  const taskIds = new Set<string>([
    ...result.seedTasks,
    ...result.observedImpactedTasks,
    ...result.inferredImpactedTasks
  ]);
  const elements: cytoscape.ElementDefinition[] = [];
  for (const taskPath of taskIds) {
    const node = nodeByPath.get(taskPath);
    const mod = node?.module ?? moduleOfTaskPath(taskPath);
    elements.push(
      makeTaskNodeElement({
        taskPath,
        modulePath: mod,
        label: truncateLabel(stripModulePrefix(taskPath, mod), 28),
        fontScale,
        classes: seedSet.has(taskPath) ? CY_CLASSES.ENDPOINT_ORIGIN : CY_CLASSES.BLAST_HL,
        hoverCard: {
          shortName: stripModulePrefix(taskPath, mod),
          badge: seedSet.has(taskPath) ? "ORIGIN TASK" : "IMPACTED TASK",
          fullPath: `${taskPath} · ${node?.taskType.split(".").pop() ?? ""}`,
          metrics: [{ label: "Module", value: mod }]
        }
      })
    );
  }
  const seenEdges = new Set<string>();
  let edgeCount = 0;
  for (const edge of result.impactEdges) {
    if (!taskIds.has(edge.from) || !taskIds.has(edge.to)) continue;
    const id = focusEdgeId(edge.from, edge.to, edge.type);
    if (seenEdges.has(id)) continue;
    seenEdges.add(id);
    edgeCount += 1;
    elements.push(
      makeGraphEdgeElement({
        id,
        kind: CY_EDGE_KINDS.TASK,
        source: edge.from,
        target: edge.to,
        edgeWidth: 2.1,
        classes: CY_CLASSES.BLAST_HL,
        extraData: {
          [CY_DATA_KEYS.EDGE_TYPE]: edge.type,
          [CY_DATA_KEYS.BRIDGE]: bridgeMap.get(`${edge.from}->${edge.to}::${edge.type}`)
        }
      })
    );
  }

  return {
    elements,
    renderedNodeIds: taskIds,
    metrics: {
      level: GRAPH_VIEW_LEVELS.FOCUS,
      internalNodes: taskIds.size,
      externalStubs: 0,
      externalTasks: 0,
      edges: edgeCount,
      hiddenTransitiveEdges: 0
    }
  };
}

export function buildHighlightOverlayFromBlast(
  payload: UiSnapshotPayload,
  result: BlastRadiusResult
): HighlightOverlay {
  const nodeIds = Array.from(
    new Set([...result.seedTasks, ...result.observedImpactedTasks, ...result.inferredImpactedTasks])
  );
  const moduleIds = Array.from(new Set([...(result.seedModules ?? []), ...result.impactedModules]));
  const edges = result.impactEdges.map((e) => ({ from: e.from, to: e.to }));
  const moduleEdges = (result.moduleGraph?.edges ?? []).map((e) => ({
    fromModule: e.fromModule,
    toModule: e.toModule
  }));
  const originIds = Array.from(new Set([...result.seedTasks, ...(result.seedModules ?? [])]));

  return {
    mode: "blast",
    title: `Blast ${result.target}`,
    granularity: result.granularity ?? "module",
    nodeIds,
    moduleIds,
    edges,
    moduleEdges,
    endpointFromIds: [],
    endpointToIds: [],
    originIds,
    taskModules: mapTaskModules(payload, nodeIds)
  };
}
