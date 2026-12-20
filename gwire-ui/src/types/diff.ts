import type { GraphEdge, GraphNode, ModuleDependencyEdge } from "./snapshot";

export const DIFF_WARNING_KINDS = {
  MISSING_COLLECTOR: "MISSING_COLLECTOR",
  GRADLE_VERSION_MISMATCH: "GRADLE_VERSION_MISMATCH",
  EXTRACTOR_VERSION_MISMATCH: "EXTRACTOR_VERSION_MISMATCH",
  REQUESTED_TASKS_MISMATCH: "REQUESTED_TASKS_MISMATCH"
} as const;
export type DiffWarningKind = (typeof DIFF_WARNING_KINDS)[keyof typeof DIFF_WARNING_KINDS];

export const DIFF_STATUSES = {
  ADDED: "added",
  REMOVED: "removed",
  UNCHANGED: "unchanged"
} as const;
export type DiffStatus = (typeof DIFF_STATUSES)[keyof typeof DIFF_STATUSES];

export const GRAPH_VIEW_LEVELS = {
  MODULES: "modules",
  MODULE: "module",
  FOCUS: "focus",
  DIFF: "diff"
} as const;
export type GraphViewLevel = (typeof GRAPH_VIEW_LEVELS)[keyof typeof GRAPH_VIEW_LEVELS];

export interface DiffWarning {
  kind: DiffWarningKind;
  message: string;
}

export interface HighlightOverlay {
  mode: "why" | "blast";
  title: string;
  granularity: "module" | "task";
  nodeIds: string[];
  moduleIds: string[];
  edges: Array<{ from: string; to: string }>;
  moduleEdges: Array<{ fromModule: string; toModule: string }>;
  endpointFromIds: string[];
  endpointToIds: string[];
  originIds: string[];
  taskModules: Record<string, string>;
}

export interface GraphDiff {
  baselineRootProject: string;
  currentRootProject: string;
  structuredWarnings?: DiffWarning[];
  addedNodes: GraphNode[];
  removedNodes: GraphNode[];
  addedEdges: GraphEdge[];
  removedEdges: GraphEdge[];
  addedModuleEdges: ModuleDependencyEdge[];
  removedModuleEdges: ModuleDependencyEdge[];
}

export interface SubgraphMetrics {
  level: GraphViewLevel;
  internalNodes: number;
  externalStubs: number;
  externalTasks: number;
  edges: number;
  hiddenTransitiveEdges: number;
}
