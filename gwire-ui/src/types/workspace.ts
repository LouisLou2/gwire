import type { EdgeType } from "./enums";

export const THEME_MODES = ["light", "dark", "system"] as const;
export type ThemeMode = (typeof THEME_MODES)[number];

export const LANGUAGE_CODES = ["en", "zh-CN"] as const;
export type LanguageCode = (typeof LANGUAGE_CODES)[number];

export const LAYOUT_DIRECTIONS = ["LR", "TB"] as const;
export type LayoutDirection = (typeof LAYOUT_DIRECTIONS)[number];

export const EXTERNAL_NODE_MODES = ["internal", "stubs", "all"] as const;
export type ExternalNodeMode = (typeof EXTERNAL_NODE_MODES)[number];

export const IDE_SCHEMES = ["idea", "vscode"] as const;
export type IdeScheme = (typeof IDE_SCHEMES)[number];

export const PALETTE_FILTERS = ["all", "modules", "tasks"] as const;
export type PaletteFilterKind = (typeof PALETTE_FILTERS)[number];

export const CY_NODE_KINDS = {
  MODULE: "module",
  TASK: "task",
  STUB: "stub",
  NAMESPACE: "namespace"
} as const;
export type CytoscapeNodeKind = (typeof CY_NODE_KINDS)[keyof typeof CY_NODE_KINDS];

export const CY_EDGE_KINDS = {
  MODULE: "module",
  TASK: "task",
  STUB: "stub",
  NAMESPACE: "namespace"
} as const;
export type CytoscapeEdgeKind = (typeof CY_EDGE_KINDS)[keyof typeof CY_EDGE_KINDS];

export const WORKSPACE_SURFACES = {
  ARCHITECTURE: "architecture",
  DIAGNOSTICS: "diagnostics",
  LIVE_RUN: "live-run"
} as const;
export type WorkspaceSurface = (typeof WORKSPACE_SURFACES)[keyof typeof WORKSPACE_SURFACES];

export const LIVE_RUN_VIEWS = {
  TIMELINE: "timeline",
  CACHE_DOCTOR: "cache-doctor"
} as const;
export type LiveRunView = (typeof LIVE_RUN_VIEWS)[keyof typeof LIVE_RUN_VIEWS];

export const DOCUMENT_TAB_KINDS = {
  MODULES: "modules",
  MODULE_TASKS: "module-tasks",
  WHY_PATH: "why-path",
  BLAST_RADIUS: "blast-radius",
  DIFF: "diff"
} as const;
export type DocumentTabKind = (typeof DOCUMENT_TAB_KINDS)[keyof typeof DOCUMENT_TAB_KINDS];

export type EntityRef =
  | { runId: string; kind: "module"; module: string }
  | { runId: string; kind: "task"; taskPath: string; module: string }
  | { runId: string; kind: "stub"; module: string; focusModule: string }
  | { runId: string; kind: "module-edge"; fromModule: string; toModule: string }
  | { runId: string; kind: "task-edge"; from: string; to: string; edgeType: EdgeType }
  | { runId: string; kind: "diff-module"; baselineRunId: string; module: string }
  | { runId: string; kind: "diff-task"; baselineRunId: string; taskPath: string; module: string };

export interface UiPreferences {
  theme: ThemeMode;
  fontScale?: number;
  language: LanguageCode;
  layoutDirection: LayoutDirection;
  externalNodeMode: ExternalNodeMode;
  hideTransitiveEdges: boolean;
  inspectorWidth?: number;
  sidebarCollapsed?: boolean;
  leftRailWidth?: number;
  leftRailCollapsed?: boolean;
  ideScheme?: IdeScheme;
}
