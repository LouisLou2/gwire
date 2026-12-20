import type cytoscape from "cytoscape";
import { focusEdgeId, moduleOfTaskPath } from "@/lib/entityIds";
import {
  CY_EDGE_KINDS,
  GRAPH_VIEW_LEVELS,
  type HighlightOverlay,
  type PathQueryResult,
  type PathStep,
  type UiSnapshotPayload
} from "@/types";
import { CY_CLASSES, CY_DATA_KEYS } from "../theme/cyClasses";
import { makeGraphEdgeElement, makeTaskNodeElement, type BuiltTabGraph } from "./graphAssembly";
import { stripModulePrefix, truncateLabel } from "./graphHelpers";

export function mapTaskModules(
  payload: UiSnapshotPayload,
  ids: Iterable<string>
): Record<string, string> {
  const byPath = new Map(payload.snapshot.nodes.map((n) => [n.path, n.module]));
  const result: Record<string, string> = {};
  for (const id of ids) {
    result[id] = byPath.get(id) ?? moduleOfTaskPath(id);
  }
  return result;
}

export function buildWhyPathGraph(
  payload: UiSnapshotPayload,
  result: PathQueryResult,
  fontScale: number
): BuiltTabGraph {
  const nodeByPath = new Map(payload.snapshot.nodes.map((n) => [n.path, n]));
  const bridgeMap = new Map(
    payload.taskEdgeBridges.map((b) => [`${b.from}->${b.to}::${b.type}`, b])
  );
  const rootSet = new Set(payload.snapshot.requestedTasks);

  const nodeIds = new Set<string>();
  const fromIds = new Set<string>();
  const toIds = new Set<string>();
  const seenEdges = new Set<string>();
  const elements: cytoscape.ElementDefinition[] = [];

  for (const path of result.paths) {
    path.forEach((step, idx) => {
      nodeIds.add(step.edge.from);
      nodeIds.add(step.edge.to);
      if (idx === 0) fromIds.add(step.edge.from);
      if (idx === path.length - 1) toIds.add(step.edge.to);
    });
  }

  for (const pathId of nodeIds) {
    const node = nodeByPath.get(pathId);
    const mod = node?.module ?? moduleOfTaskPath(pathId);
    const classes: string[] = [CY_CLASSES.WHY_HL];
    if (fromIds.has(pathId)) classes.push(CY_CLASSES.ENDPOINT_FROM);
    if (toIds.has(pathId)) classes.push(CY_CLASSES.ENDPOINT_TO);

    elements.push(
      makeTaskNodeElement({
        taskPath: pathId,
        modulePath: mod,
        label: truncateLabel(stripModulePrefix(pathId, mod), 28),
        fontScale,
        badgeCount: 1,
        classes: classes.join(" "),
        hoverCard: {
          shortName: stripModulePrefix(pathId, mod),
          badge: toIds.has(pathId) ? "TARGET" : fromIds.has(pathId) ? "SOURCE" : "PATH NODE",
          fullPath: `${pathId} · ${node?.taskType.split(".").pop() ?? ""}`,
          metrics: [{ label: "Module", value: mod }]
        },
        extraData: { [CY_DATA_KEYS.IS_REQUESTED_ROOT]: rootSet.has(pathId) }
      })
    );
  }

  let edgeCount = 0;
  for (const path of result.paths) {
    for (const step of path) {
      const id = focusEdgeId(step.edge.from, step.edge.to, step.edge.type);
      if (seenEdges.has(id)) continue;
      seenEdges.add(id);
      edgeCount += 1;
      elements.push(
        makeGraphEdgeElement({
          id,
          kind: CY_EDGE_KINDS.TASK,
          source: step.edge.from,
          target: step.edge.to,
          edgeWidth: 2.3,
          showEdgeLabel: true,
          edgeLabel: step.edge.type,
          classes: CY_CLASSES.WHY_HL,
          hoverCard: {
            shortName: `${step.edge.from} -> ${step.edge.to}`,
            badge: step.edge.type,
            fullPath: step.primaryConfigs?.join(", ") || step.edge.provenance,
            metrics: [
              { label: "Provenance", value: step.edge.provenance },
              { label: "Config", value: step.edge.configName ?? "-" }
            ]
          },
          extraData: {
            [CY_DATA_KEYS.EDGE_TYPE]: step.edge.type,
            [CY_DATA_KEYS.BRIDGE]: bridgeMap.get(`${step.edge.from}->${step.edge.to}::${step.edge.type}`)
          }
        })
      );
    }
  }

  return {
    elements,
    renderedNodeIds: nodeIds,
    metrics: {
      level: GRAPH_VIEW_LEVELS.FOCUS,
      internalNodes: nodeIds.size,
      externalStubs: 0,
      externalTasks: 0,
      edges: edgeCount,
      hiddenTransitiveEdges: 0
    }
  };
}

export function buildHighlightOverlayFromPath(
  payload: UiSnapshotPayload,
  result: PathQueryResult
): HighlightOverlay {
  const nodeIds = new Set<string>();
  const moduleIds = new Set<string>();
  const fromIds = new Set<string>();
  const toIds = new Set<string>();
  const edges: Array<{ from: string; to: string }> = [];
  const moduleEdges: Array<{ fromModule: string; toModule: string }> = [];
  const nodeModMap = new Map(payload.snapshot.nodes.map((n) => [n.path, n.module]));

  for (const path of result.paths) {
    path.forEach((step: PathStep, idx) => {
      nodeIds.add(step.edge.from);
      nodeIds.add(step.edge.to);
      edges.push({ from: step.edge.from, to: step.edge.to });
      const fm = nodeModMap.get(step.edge.from);
      const tm = nodeModMap.get(step.edge.to);
      if (fm) moduleIds.add(fm);
      if (tm) moduleIds.add(tm);
      if (fm && tm && fm !== tm) moduleEdges.push({ fromModule: fm, toModule: tm });
      if (idx === 0) fromIds.add(step.edge.from);
      if (idx === path.length - 1) toIds.add(step.edge.to);
    });
  }
  for (const mp of result.modulePaths ?? []) {
    for (const m of mp.modules) moduleIds.add(m);
    for (const h of mp.hops) moduleEdges.push({ fromModule: h.fromModule, toModule: h.toModule });
  }

  return {
    mode: "why",
    title: result.from ? `${result.from} -> ${result.to}` : `Why ${result.to}`,
    granularity: "task",
    nodeIds: Array.from(nodeIds),
    moduleIds: Array.from(moduleIds),
    edges,
    moduleEdges,
    endpointFromIds: Array.from(fromIds),
    endpointToIds: Array.from(toIds),
    originIds: [],
    taskModules: mapTaskModules(payload, nodeIds)
  };
}
