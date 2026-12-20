import type cytoscape from "cytoscape";
import { diffModuleEdgeId, diffTaskEdgeId } from "@/lib/entityIds";
import {
  CY_EDGE_KINDS,
  DIFF_STATUSES,
  GRAPH_VIEW_LEVELS,
  type DiffStatus,
  type GraphDiff,
  type GraphEdge,
  type GraphNode,
  type UiSnapshotPayload
} from "@/types";
import { CY_DATA_KEYS } from "../theme/cyClasses";
import { analyzeGraphDiff, DIFF_CLASS_BY_STATUS } from "./diffAnalysis";
import {
  makeGraphEdgeElement,
  makeModuleNodeElement,
  makeTaskNodeElement,
  type BuiltTabGraph
} from "./graphAssembly";
import { stripModulePrefix, truncateLabel } from "./graphHelpers";

export { analyzeGraphDiff, type DiffAnalysisSummary, type ModuleDiffDelta } from "./diffAnalysis";

export function buildModuleDiffGraph(
  payload: UiSnapshotPayload,
  diff: GraphDiff,
  hideUnchanged: boolean,
  fontScale: number
): BuiltTabGraph {
  const summary = analyzeGraphDiff(payload, diff);
  const addedPairSet = new Set(diff.addedModuleEdges.map((e) => `${e.fromModule}->${e.toModule}`));
  const removedPairSet = new Set(diff.removedModuleEdges.map((e) => `${e.fromModule}->${e.toModule}`));

  const visibleModules = new Set<string>();
  const elements: cytoscape.ElementDefinition[] = [];

  for (const delta of summary.moduleDeltas) {
    const isChanged = delta.status !== DIFF_STATUSES.UNCHANGED;
    if (hideUnchanged && !isChanged) continue;
    visibleModules.add(delta.module);
    const suffix =
      delta.addedTasks > 0 || delta.removedTasks > 0
        ? ` (+${delta.addedTasks}/-${delta.removedTasks})`
        : "";
    const label = `${delta.module === ":" ? "(root)" : truncateLabel(delta.module, 24)}${suffix}`;
    elements.push(
      makeModuleNodeElement({
        modulePath: delta.module,
        label,
        fontScale,
        badgeCount: isChanged ? 1 : 0,
        classes: DIFF_CLASS_BY_STATUS[delta.status],
        hoverCard: {
          shortName: delta.module,
          badge: delta.status.toUpperCase(),
          fullPath: isChanged ? "Click module to drill into task diff" : "Unchanged module context",
          metrics: [
            { label: "Added Tasks", value: delta.addedTasks },
            { label: "Removed Tasks", value: delta.removedTasks }
          ]
        },
        extraData: { [CY_DATA_KEYS.DIFF_STATUS]: delta.status }
      })
    );
  }

  let edges = 0;
  const seenPairs = new Set<string>();
  const pushEdge = (fromModule: string, toModule: string, status: DiffStatus) => {
    const key = `${status}:${fromModule}->${toModule}`;
    if (seenPairs.has(key) || fromModule === toModule) return;
    if (!visibleModules.has(fromModule) || !visibleModules.has(toModule)) return;
    seenPairs.add(key);
    edges += 1;
    elements.push(
      makeGraphEdgeElement({
        id: diffModuleEdgeId(fromModule, toModule, status),
        kind: CY_EDGE_KINDS.MODULE,
        source: fromModule,
        target: toModule,
        edgeWidth: status === DIFF_STATUSES.UNCHANGED ? 1.2 : 2.2,
        classes: DIFF_CLASS_BY_STATUS[status],
        extraData: { [CY_DATA_KEYS.DIFF_STATUS]: status }
      })
    );
  };

  for (const me of diff.addedModuleEdges) pushEdge(me.fromModule, me.toModule, DIFF_STATUSES.ADDED);
  for (const me of diff.removedModuleEdges) pushEdge(me.fromModule, me.toModule, DIFF_STATUSES.REMOVED);
  if (!hideUnchanged) {
    for (const c of payload.modules.couplings) {
      if (!c.isDirect) continue;
      const pair = `${c.fromModule}->${c.toModule}`;
      if (!addedPairSet.has(pair) && !removedPairSet.has(pair)) {
        pushEdge(c.fromModule, c.toModule, DIFF_STATUSES.UNCHANGED);
      }
    }
  }

  return {
    elements,
    renderedNodeIds: visibleModules,
    metrics: {
      level: GRAPH_VIEW_LEVELS.DIFF,
      internalNodes: visibleModules.size,
      externalStubs: 0,
      externalTasks: 0,
      edges,
      hiddenTransitiveEdges: 0
    }
  };
}

export function buildModuleTaskDiffGraph(
  payload: UiSnapshotPayload,
  diff: GraphDiff,
  modulePath: string,
  hideUnchanged: boolean,
  fontScale: number
): BuiltTabGraph {
  const addedMap = new Map(diff.addedNodes.map((n) => [n.path, n]));
  const removedMap = new Map(diff.removedNodes.map((n) => [n.path, n]));
  const currentMap = new Map(payload.snapshot.nodes.map((n) => [n.path, n]));
  const nodeLookup = new Map<string, GraphNode>([...currentMap.entries(), ...removedMap.entries()]);

  const moduleTaskPaths = new Set<string>();
  for (const n of currentMap.values()) {
    if (n.module === modulePath) moduleTaskPaths.add(n.path);
  }
  for (const n of removedMap.values()) {
    if (n.module === modulePath) moduleTaskPaths.add(n.path);
  }

  const candidateEdges: Array<{ edge: GraphEdge; status: DiffStatus }> = [];
  for (const e of diff.addedEdges) {
    if (moduleTaskPaths.has(e.from) || moduleTaskPaths.has(e.to)) {
      candidateEdges.push({ edge: e, status: DIFF_STATUSES.ADDED });
    }
  }
  for (const e of diff.removedEdges) {
    if (moduleTaskPaths.has(e.from) || moduleTaskPaths.has(e.to)) {
      candidateEdges.push({ edge: e, status: DIFF_STATUSES.REMOVED });
    }
  }
  const addedEdgeKeys = new Set(diff.addedEdges.map((e) => `${e.from}->${e.to}::${e.type}`));
  const removedEdgeKeys = new Set(diff.removedEdges.map((e) => `${e.from}->${e.to}::${e.type}`));
  if (!hideUnchanged) {
    for (const e of payload.snapshot.edges) {
      if (!moduleTaskPaths.has(e.from) || !moduleTaskPaths.has(e.to)) continue;
      const key = `${e.from}->${e.to}::${e.type}`;
      if (!addedEdgeKeys.has(key) && !removedEdgeKeys.has(key)) {
        candidateEdges.push({ edge: e, status: DIFF_STATUSES.UNCHANGED });
      }
    }
  }

  const visibleTaskIds = new Set<string>();
  for (const p of moduleTaskPaths) {
    const status = addedMap.has(p)
      ? DIFF_STATUSES.ADDED
      : removedMap.has(p)
        ? DIFF_STATUSES.REMOVED
        : DIFF_STATUSES.UNCHANGED;
    if (!hideUnchanged || status !== DIFF_STATUSES.UNCHANGED) visibleTaskIds.add(p);
  }
  for (const { edge } of candidateEdges) {
    visibleTaskIds.add(edge.from);
    visibleTaskIds.add(edge.to);
  }

  const elements: cytoscape.ElementDefinition[] = [];
  for (const taskPath of visibleTaskIds) {
    const node = nodeLookup.get(taskPath);
    const status = addedMap.has(taskPath)
      ? DIFF_STATUSES.ADDED
      : removedMap.has(taskPath)
        ? DIFF_STATUSES.REMOVED
        : DIFF_STATUSES.UNCHANGED;
    const isExt = (node?.module ?? modulePath) !== modulePath;
    const short = isExt ? taskPath : stripModulePrefix(taskPath, modulePath);
    const prefix = status === DIFF_STATUSES.ADDED ? "+ " : status === DIFF_STATUSES.REMOVED ? "- " : "";
    elements.push(
      makeTaskNodeElement({
        taskPath,
        modulePath: node?.module ?? modulePath,
        label: `${prefix}${truncateLabel(short, 28)}`,
        fontScale,
        classes: DIFF_CLASS_BY_STATUS[status],
        hoverCard: {
          shortName: short,
          badge: status.toUpperCase(),
          fullPath: `${taskPath} · ${node?.taskType.split(".").pop() ?? ""}`,
          metrics: [{ label: "Module", value: node?.module ?? modulePath }]
        },
        extraData: { [CY_DATA_KEYS.IS_EXTERNAL]: isExt, [CY_DATA_KEYS.DIFF_STATUS]: status }
      })
    );
  }

  let edges = 0;
  for (const { edge, status } of candidateEdges) {
    edges += 1;
    elements.push(
      makeGraphEdgeElement({
        id: diffTaskEdgeId(edge.from, edge.to, edge.type, status),
        kind: CY_EDGE_KINDS.TASK,
        source: edge.from,
        target: edge.to,
        edgeWidth: status === DIFF_STATUSES.UNCHANGED ? 1.2 : 2.1,
        classes: DIFF_CLASS_BY_STATUS[status],
        extraData: { [CY_DATA_KEYS.EDGE_TYPE]: edge.type, [CY_DATA_KEYS.DIFF_STATUS]: status }
      })
    );
  }

  return {
    elements,
    renderedNodeIds: visibleTaskIds,
    metrics: {
      level: GRAPH_VIEW_LEVELS.DIFF,
      internalNodes: visibleTaskIds.size,
      externalStubs: 0,
      externalTasks: 0,
      edges,
      hiddenTransitiveEdges: 0
    }
  };
}
