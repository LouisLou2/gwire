import type cytoscape from "cytoscape";
import { stubEdgeId, stubNodeId } from "@/lib/entityIds";
import {
  CY_EDGE_KINDS,
  EDGE_TYPES,
  GRAPH_VIEW_LEVELS,
  TASK_ROLES,
  type EdgeType,
  type ExternalNodeMode,
  type SubgraphMetrics,
  type UiSnapshotPayload,
  type UiTaskEdgeBridge
} from "@/types";
import { CY_CLASSES, CY_DATA_KEYS } from "../theme/cyClasses";
import {
  computeEdgeWidth,
  makeGraphEdgeElement,
  makeStubNodeElement,
  makeTaskBridgeEdgeElement,
  makeTaskNodeElement,
  type BuiltTabGraph
} from "./graphAssembly";
import { edgePriority, stripModulePrefix, truncateLabel } from "./graphHelpers";

export interface ModuleTasksTabMetrics extends SubgraphMetrics {
  hiddenLifecycleAnchors: number;
}

export function buildModuleTasksTabGraph(
  payload: UiSnapshotPayload,
  focusModule: string,
  externalNodeMode: ExternalNodeMode,
  showLifecycleAnchors: boolean,
  fontScale: number
): BuiltTabGraph<ModuleTasksTabMetrics> {
  const requestedSet = new Set(payload.snapshot.requestedTasks);
  const nodeByPath = new Map(payload.snapshot.nodes.map((n) => [n.path, n]));
  const moduleNodes = payload.snapshot.nodes.filter((n) => n.module === focusModule);

  let hiddenLifecycleAnchors = 0;
  const visibleInternal = moduleNodes.filter((n) => {
    const isAnchor = n.taskRole === TASK_ROLES.LIFECYCLE_ANCHOR;
    if (isAnchor && !showLifecycleAnchors) {
      hiddenLifecycleAnchors += 1;
      return false;
    }
    return true;
  });

  const internalPaths = new Set(visibleInternal.map((n) => n.path));
  const renderedNodeIds = new Set<string>();
  const elements: cytoscape.ElementDefinition[] = [];

  for (const node of visibleInternal) {
    renderedNodeIds.add(node.path);
    const shortName = stripModulePrefix(node.path, focusModule);
    const isAnchor = node.taskRole === TASK_ROLES.LIFECYCLE_ANCHOR;
    elements.push(
      makeTaskNodeElement({
        taskPath: node.path,
        modulePath: node.module,
        label: truncateLabel(shortName, 28),
        fontScale,
        badgeCount: isAnchor ? 1 : 0,
        classes: isAnchor ? CY_CLASSES.LIFECYCLE_ANCHOR : undefined,
        hoverCard: {
          shortName,
          badge: requestedSet.has(node.path) ? "ROOT TASK" : isAnchor ? "LIFECYCLE ANCHOR" : "WORK TASK",
          fullPath: `${node.path} · ${node.taskType.split(".").pop() ?? node.taskType}`,
          metrics: [
            { label: "Module", value: node.module },
            { label: "Fan-In", value: node.inDegree },
            { label: "Fan-Out", value: node.outDegree }
          ]
        },
        extraData: {
          [CY_DATA_KEYS.TASK_ROLE]: node.taskRole ?? TASK_ROLES.WORK,
          [CY_DATA_KEYS.IS_EXTERNAL]: false,
          [CY_DATA_KEYS.IS_REQUESTED_ROOT]: requestedSet.has(node.path)
        }
      })
    );
  }

  const externalTaskIds = new Set<string>();
  const stubCounts = new Map<string, number>();
  const stubEdgeGroups = new Map<
    string,
    { source: string; target: string; bridges: UiTaskEdgeBridge[]; dominantType: EdgeType }
  >();
  let renderedEdges = 0;

  for (const bridge of payload.taskEdgeBridges) {
    const fromIn = internalPaths.has(bridge.from);
    const toIn = internalPaths.has(bridge.to);
    if (!fromIn && !toIn) continue;

    if (fromIn && toIn) {
      renderedEdges += 1;
      const highWeight =
        bridge.type === EDGE_TYPES.TRANSFORM_BRIDGE || bridge.type === EDGE_TYPES.ARTIFACT_BRIDGE;
      elements.push(
        makeTaskBridgeEdgeElement(
          bridge,
          `${stripModulePrefix(bridge.from, focusModule)} -> ${stripModulePrefix(bridge.to, focusModule)}`,
          `${bridge.from} -> ${bridge.to}`,
          bridge.configName ?? "-",
          highWeight ? 1.85 : 1.35
        )
      );
      continue;
    }

    if (externalNodeMode === "internal") continue;

    const extPath = fromIn ? bridge.to : bridge.from;
    const extModule = fromIn ? bridge.toModule : bridge.fromModule;
    const extNode = nodeByPath.get(extPath);
    if (!showLifecycleAnchors && extNode?.taskRole === TASK_ROLES.LIFECYCLE_ANCHOR) continue;

    if (externalNodeMode === "all") {
      externalTaskIds.add(extPath);
      renderedNodeIds.add(extPath);
      renderedEdges += 1;
      elements.push(
        makeTaskBridgeEdgeElement(
          bridge,
          `${bridge.from} -> ${bridge.to}`,
          `${bridge.fromModule} -> ${bridge.toModule}`,
          bridge.primaryConfigs.join(", ") || "-",
          1.55
        )
      );
      continue;
    }

    const stubId = stubNodeId(extModule);
    stubCounts.set(extModule, (stubCounts.get(extModule) ?? 0) + 1);
    const source = fromIn ? bridge.from : stubId;
    const target = toIn ? bridge.to : stubId;
    const groupKey = `${source}=>${target}`;
    const existing = stubEdgeGroups.get(groupKey);
    if (existing) {
      existing.bridges.push(bridge);
      if (edgePriority(bridge.type) > edgePriority(existing.dominantType)) {
        existing.dominantType = bridge.type;
      }
    } else {
      stubEdgeGroups.set(groupKey, { source, target, bridges: [bridge], dominantType: bridge.type });
    }
  }

  for (const extPath of externalTaskIds) {
    const extNode = nodeByPath.get(extPath);
    elements.push(
      makeTaskNodeElement({
        taskPath: extPath,
        modulePath: extNode?.module ?? "",
        label: truncateLabel(extPath, 30),
        fontScale,
        hoverCard: {
          shortName: stripModulePrefix(extPath, extNode?.module ?? ":"),
          badge: "EXT TASK",
          fullPath: `${extPath} · ${extNode?.taskType.split(".").pop() ?? ""}`,
          metrics: [
            { label: "Module", value: extNode?.module ?? "-" },
            { label: "Fan-In", value: extNode?.inDegree ?? 0 },
            { label: "Fan-Out", value: extNode?.outDegree ?? 0 }
          ]
        },
        extraData: {
          [CY_DATA_KEYS.IS_EXTERNAL]: true,
          [CY_DATA_KEYS.IS_REQUESTED_ROOT]: requestedSet.has(extPath)
        }
      })
    );
  }

  for (const [extModule, count] of stubCounts.entries()) {
    const stubId = stubNodeId(extModule);
    renderedNodeIds.add(stubId);
    elements.push(
      makeStubNodeElement({
        id: stubId,
        extModule,
        focusModule,
        edgeCount: count,
        label: truncateLabel(`${extModule} (${count})`, 28),
        fontScale
      })
    );
  }

  for (const [key, group] of stubEdgeGroups.entries()) {
    renderedEdges += 1;
    const count = group.bridges.length;
    elements.push(
      makeGraphEdgeElement({
        id: stubEdgeId(key),
        kind: CY_EDGE_KINDS.STUB,
        source: group.source,
        target: group.target,
        edgeWidth: computeEdgeWidth(count, 3.5, 1.45),
        showEdgeLabel: count > 1,
        edgeLabel: `${count}`,
        hoverCard: {
          shortName: `${group.bridges[0].from} -> ${group.bridges[0].to}`,
          badge: group.dominantType,
          fullPath: count > 1 ? `+${count - 1} aggregated edges` : group.bridges[0].provenance,
          metrics: [
            { label: "Edges", value: count },
            { label: "Config", value: group.bridges[0].primaryConfigs.join(", ") || "-" }
          ]
        },
        extraData: { [CY_DATA_KEYS.EDGE_TYPE]: group.dominantType, [CY_DATA_KEYS.BRIDGE]: group.bridges[0] }
      })
    );
  }

  return {
    elements,
    renderedNodeIds,
    metrics: {
      level: GRAPH_VIEW_LEVELS.MODULE,
      internalNodes: visibleInternal.length,
      externalStubs: stubCounts.size,
      externalTasks: externalTaskIds.size,
      edges: renderedEdges,
      hiddenTransitiveEdges: 0,
      hiddenLifecycleAnchors
    }
  };
}
