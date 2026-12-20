import type { CytoscapeEdgeKind, CytoscapeNodeKind } from "@/types";

export const CY_CLASSES = {
  SELECTED: "selected-el",
  DIMMED: "dimmed",
  HOVER_ACCENT: "hover-accent",
  OUTGOING_HL: "outgoing-hl",
  INCOMING_HL: "incoming-hl",
  DRAGGED_EDGE: "dragged-edge",
  LIFECYCLE_ANCHOR: "lifecycle-anchor",
  NAMESPACE_COLLAPSED: "ns-collapsed",
  WHY_HL: "why-hl",
  BLAST_HL: "blast-hl",
  ENDPOINT_FROM: "endpoint-from",
  ENDPOINT_TO: "endpoint-to",
  ENDPOINT_ORIGIN: "endpoint-origin",
  DIFF_ADDED: "diff-added",
  DIFF_REMOVED: "diff-removed",
  DIFF_MODIFIED: "diff-modified",
  DIFF_UNCHANGED: "diff-unchanged"
} as const;

export type CyClassName = (typeof CY_CLASSES)[keyof typeof CY_CLASSES];

export const CY_DATA_KEYS = {
  ID: "id",
  KIND: "kind",
  PARENT: "parent",
  SOURCE: "source",
  TARGET: "target",
  LABEL: "label",
  MODULE_PATH: "modulePath",
  TASK_PATH: "taskPath",
  FOCUS_MODULE: "focusModule",
  NAMESPACE: "namespace",
  TASK_ROLE: "taskRole",
  IS_EXTERNAL: "isExternal",
  IS_REQUESTED_ROOT: "isRequestedRoot",
  IS_DIRECT: "isDirect",
  IS_COLLAPSED_NS: "isCollapsedNamespace",
  DIFF_STATUS: "diffStatus",
  ENTRY_ROOT_COUNT: "entryRootCount",
  EXPORTED_SURFACE: "exportedSurface",
  FAN_IN_MODULES: "fanInModules",
  EDGE_TYPE: "edgeType",
  EDGE_WIDTH: "edgeWidth",
  SHOW_EDGE_LABEL: "showEdgeLabel",
  EDGE_LABEL: "edgeLabel",
  CARD_WIDTH: "cardWidth",
  CARD_HEIGHT: "cardHeight",
  HOVER_CARD: "hoverCard",
  COUPLING: "coupling",
  BRIDGE: "bridge",
  ELK_CURVE_STYLE: "elkCurveStyle",
  ELK_DISTANCES: "elkDistances",
  ELK_WEIGHTS: "elkWeights"
} as const;

export function cyClass(cls: CyClassName): string {
  return `.${cls}`;
}

export function cyNodeKindSelector(kind: CytoscapeNodeKind): string {
  return `node[${CY_DATA_KEYS.KIND} = "${kind}"]`;
}

export function cyEdgeKindSelector(kind: CytoscapeEdgeKind): string {
  return `edge[${CY_DATA_KEYS.KIND} = "${kind}"]`;
}
