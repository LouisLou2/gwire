import type {
  BlastGranularity,
  BlastRadiusResult,
  DocumentTabKind,
  EntityRef,
  ExternalNodeMode,
  GraphDiff,
  HighlightOverlay,
  LayoutDirection,
  PathQueryResult
} from "@/types";

export interface ViewportSnapshot {
  zoom: number;
  pan: { x: number; y: number };
}

export interface TabFilters {
  hideTransitiveEdges: boolean;
  externalNodeMode: ExternalNodeMode;
  showLifecycleAnchors: boolean;
  layoutDirection: LayoutDirection;
  collapsedNamespaces: string[];
  autoungrabifyLock: boolean;
  hideUnchanged: boolean;
  includeAllScopes: boolean;
  includeLayerObservations: boolean;
  showLifecycleAnchorHubs: boolean;
}

export interface DocumentTabInstance {
  id: string;
  runId: string;
  kind: DocumentTabKind;
  title: string;
  pinned: boolean;
  closable: boolean;
  modulePath?: string;
  diffBaselineRunId?: string;
  diffDrillModule?: string | null;
  diffData?: GraphDiff | null;
  pathFrom?: string | null;
  pathTo?: string;
  pathAll?: boolean;
  pathData?: PathQueryResult | null;
  blastTarget?: string;
  blastGranularity?: BlastGranularity;
  blastData?: BlastRadiusResult | null;
  queryLoading?: boolean;
  queryError?: string | null;
  highlightOverlay?: HighlightOverlay | null;
  viewport: ViewportSnapshot | null;
  selectedRef: EntityRef | null;
  canvasDimmed: boolean;
  filters: TabFilters;
  relayoutNonce: number;
}

export interface RunTabsState {
  tabs: Record<string, DocumentTabInstance>;
  tabOrder: string[];
  activeTabId: string;
  previewTabId: string | null;
  locateRequest: { tabId: string; ref: EntityRef; nonce: number } | null;
}

export interface ContextMenuTarget {
  x: number;
  y: number;
  ref: EntityRef | null;
  namespace?: { ns: string; collapsed: boolean };
}

export interface TabsState {
  byRunId: Record<string, RunTabsState>;
  contextMenu: ContextMenuTarget | null;
  openContextMenu: (menu: ContextMenuTarget) => void;
  closeContextMenu: () => void;
  ensureRunWorkspace: (runId: string) => void;
  activateTab: (runId: string, tabId: string) => void;
  pinTab: (runId: string, tabId: string) => void;
  closeTab: (runId: string, tabId: string) => void;
  openModuleTasksTab: (
    runId: string,
    modulePath: string,
    opts?: { pinned?: boolean; selection?: EntityRef | null; dimCanvas?: boolean }
  ) => string;
  openDiffTab: (
    runId: string,
    baselineRunId: string,
    opts?: { pinned?: boolean; drillModule?: string | null }
  ) => Promise<string>;
  setDiffDrillModule: (runId: string, tabId: string, modulePath: string | null) => void;
  openWhyPathTab: (
    runId: string,
    from: string | null | undefined,
    to: string,
    all?: boolean,
    opts?: { pinned?: boolean }
  ) => Promise<string>;
  openBlastRadiusTab: (
    runId: string,
    target: string,
    granularity?: BlastGranularity,
    opts?: { pinned?: boolean }
  ) => Promise<string>;
  applyTabHighlightOverlay: (runId: string, tabId: string, overlay: HighlightOverlay | null) => void;
  highlightInCurrentView: (
    runId: string,
    tabId: string,
    mode: "why" | "blast",
    target: string,
    from?: string
  ) => Promise<void>;
  updateTabFilters: (runId: string, tabId: string, patch: Partial<TabFilters>) => void;
  toggleNamespaceCollapsed: (runId: string, tabId: string, ns: string) => void;
  setAllNamespacesCollapsed: (runId: string, tabId: string, namespaces: string[]) => void;
  triggerRelayout: (runId: string, tabId: string) => void;
  saveTabViewport: (runId: string, tabId: string, viewport: ViewportSnapshot) => void;
  setTabSelection: (
    runId: string,
    tabId: string,
    ref: EntityRef | null,
    dimCanvas: boolean
  ) => void;
  clearTabDimming: (runId: string, tabId: string) => void;
  inspect: (ref: EntityRef) => void;
  locate: (ref: EntityRef) => void;
}

export type TabsSet = (fn: (state: TabsState) => TabsState) => void;
export type TabsGet = () => TabsState;
