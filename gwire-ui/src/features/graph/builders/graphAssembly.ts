import type cytoscape from "cytoscape";
import { CY_DATA_KEYS } from "@/features/graph/theme/cyClasses";
import type { GraphHoverData } from "./graphHelpers";
import { measureNodeCard } from "./measureNode";
import { taskEdgeId } from "@/lib/entityIds";
import {
  CY_EDGE_KINDS,
  CY_NODE_KINDS,
  GRAPH_VIEW_LEVELS,
  type CytoscapeEdgeKind,
  type SubgraphMetrics,
  type UiTaskEdgeBridge
} from "@/types";

export interface BuiltTabGraph<M extends SubgraphMetrics = SubgraphMetrics> {
  elements: cytoscape.ElementDefinition[];
  metrics: M;
  renderedNodeIds: Set<string>;
}

export function emptyTabGraph(): BuiltTabGraph {
  return {
    elements: [],
    renderedNodeIds: new Set<string>(),
    metrics: {
      level: GRAPH_VIEW_LEVELS.FOCUS,
      internalNodes: 0,
      externalStubs: 0,
      externalTasks: 0,
      edges: 0,
      hiddenTransitiveEdges: 0
    }
  };
}

export function computeEdgeWidth(count: number, max = 4.0, base = 1.35): number {
  return Number(Math.min(max, base + Math.log2(Math.max(1, count)) * 0.65).toFixed(2));
}

export function makeModuleNodeElement(opts: {
  id?: string;
  modulePath: string;
  label: string;
  fontScale: number;
  badgeCount?: number;
  parent?: string;
  classes?: string;
  hoverCard: GraphHoverData;
  extraData?: Record<string, unknown>;
}): cytoscape.ElementDefinition {
  const size = measureNodeCard({
    label: opts.label,
    fontScale: opts.fontScale,
    badgeCount: opts.badgeCount
  });
  return {
    ...(opts.classes ? { classes: opts.classes } : {}),
    data: {
      [CY_DATA_KEYS.ID]: opts.id ?? opts.modulePath,
      ...(opts.parent ? { [CY_DATA_KEYS.PARENT]: opts.parent } : {}),
      [CY_DATA_KEYS.KIND]: CY_NODE_KINDS.MODULE,
      [CY_DATA_KEYS.MODULE_PATH]: opts.modulePath,
      [CY_DATA_KEYS.LABEL]: opts.label,
      [CY_DATA_KEYS.CARD_WIDTH]: size.width,
      [CY_DATA_KEYS.CARD_HEIGHT]: size.height,
      [CY_DATA_KEYS.HOVER_CARD]: opts.hoverCard,
      ...opts.extraData
    }
  };
}

export function makeTaskNodeElement(opts: {
  taskPath: string;
  modulePath: string;
  label: string;
  fontScale: number;
  badgeCount?: number;
  classes?: string;
  hoverCard: GraphHoverData;
  extraData?: Record<string, unknown>;
}): cytoscape.ElementDefinition {
  const size = measureNodeCard({
    label: opts.label,
    fontScale: opts.fontScale,
    badgeCount: opts.badgeCount
  });
  return {
    ...(opts.classes ? { classes: opts.classes } : {}),
    data: {
      [CY_DATA_KEYS.ID]: opts.taskPath,
      [CY_DATA_KEYS.KIND]: CY_NODE_KINDS.TASK,
      [CY_DATA_KEYS.TASK_PATH]: opts.taskPath,
      [CY_DATA_KEYS.MODULE_PATH]: opts.modulePath,
      [CY_DATA_KEYS.LABEL]: opts.label,
      [CY_DATA_KEYS.CARD_WIDTH]: size.width,
      [CY_DATA_KEYS.CARD_HEIGHT]: size.height,
      [CY_DATA_KEYS.HOVER_CARD]: opts.hoverCard,
      ...opts.extraData
    }
  };
}

export function makeGraphEdgeElement(opts: {
  id: string;
  kind: CytoscapeEdgeKind;
  source: string;
  target: string;
  edgeWidth?: number;
  showEdgeLabel?: boolean;
  edgeLabel?: string;
  classes?: string;
  hoverCard?: GraphHoverData;
  extraData?: Record<string, unknown>;
}): cytoscape.ElementDefinition {
  return {
    ...(opts.classes ? { classes: opts.classes } : {}),
    data: {
      [CY_DATA_KEYS.ID]: opts.id,
      [CY_DATA_KEYS.KIND]: opts.kind,
      [CY_DATA_KEYS.SOURCE]: opts.source,
      [CY_DATA_KEYS.TARGET]: opts.target,
      ...(opts.edgeWidth !== undefined ? { [CY_DATA_KEYS.EDGE_WIDTH]: opts.edgeWidth } : {}),
      [CY_DATA_KEYS.SHOW_EDGE_LABEL]: opts.showEdgeLabel ?? false,
      ...(opts.edgeLabel !== undefined ? { [CY_DATA_KEYS.EDGE_LABEL]: opts.edgeLabel } : {}),
      ...(opts.hoverCard ? { [CY_DATA_KEYS.HOVER_CARD]: opts.hoverCard } : {}),
      ...opts.extraData
    }
  };
}

export function makeStubNodeElement(opts: {
  id: string;
  extModule: string;
  focusModule: string;
  edgeCount: number;
  label: string;
  fontScale: number;
}): cytoscape.ElementDefinition {
  const size = measureNodeCard({ label: opts.label, fontScale: opts.fontScale, badgeCount: 1 });
  return {
    data: {
      [CY_DATA_KEYS.ID]: opts.id,
      [CY_DATA_KEYS.KIND]: CY_NODE_KINDS.STUB,
      [CY_DATA_KEYS.MODULE_PATH]: opts.extModule,
      [CY_DATA_KEYS.FOCUS_MODULE]: opts.focusModule,
      [CY_DATA_KEYS.LABEL]: opts.label,
      [CY_DATA_KEYS.CARD_WIDTH]: size.width,
      [CY_DATA_KEYS.CARD_HEIGHT]: size.height,
      [CY_DATA_KEYS.HOVER_CARD]: {
        shortName: opts.extModule,
        badge: "EXT STUB",
        fullPath: `Double-click to open ${opts.extModule}`,
        metrics: [
          { label: "Edges", value: opts.edgeCount },
          { label: "Target", value: opts.focusModule }
        ]
      } satisfies GraphHoverData
    }
  };
}

export function makeTaskBridgeEdgeElement(
  bridge: UiTaskEdgeBridge,
  shortName: string,
  fullPath: string,
  configValue: string,
  edgeWidth: number
): cytoscape.ElementDefinition {
  return makeGraphEdgeElement({
    id: taskEdgeId(bridge.from, bridge.to, bridge.type),
    kind: CY_EDGE_KINDS.TASK,
    source: bridge.from,
    target: bridge.to,
    edgeWidth,
    edgeLabel: bridge.type,
    hoverCard: {
      shortName,
      badge: bridge.type,
      fullPath,
      metrics: [
        { label: "Provenance", value: bridge.provenance },
        { label: "Config", value: configValue }
      ]
    },
    extraData: { [CY_DATA_KEYS.EDGE_TYPE]: bridge.type, [CY_DATA_KEYS.BRIDGE]: bridge }
  });
}
