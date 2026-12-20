import type cytoscape from "cytoscape";
import { moduleEdgeId, stubNodeId, taskEdgeId } from "@/lib/entityIds";
import {
  CY_NODE_KINDS,
  type EntityRef,
  type ExternalNodeMode,
  type ModuleCouplingSummary,
  type UiTaskEdgeBridge
} from "@/types";
import type { GraphHoverData } from "../builders/graphHelpers";
import { CY_CLASSES, CY_DATA_KEYS, cyClass } from "../theme/cyClasses";

export interface CanvasContextMenuPayload {
  x: number;
  y: number;
  ref: EntityRef | null;
  namespace?: { ns: string; collapsed: boolean };
}

export interface CanvasEventHandlers {
  onTapBackground: () => void;
  onSelectRef: (ref: EntityRef) => void;
  onDrillModule: (modulePath: string) => void;
  onToggleNamespace: (ns: string) => void;
  onContextMenuNode?: (payload: CanvasContextMenuPayload) => void;
  onViewportChange: (viewport: { zoom: number; pan: { x: number; y: number } }) => void;
}

export function resolveSelectedElementId(
  ref: EntityRef | null,
  externalNodeMode: ExternalNodeMode,
  cy?: cytoscape.Core | null
): string | null {
  if (!ref) return null;
  switch (ref.kind) {
    case "module":
      return ref.module;
    case "task":
      if (externalNodeMode === "stubs" && cy && cy.getElementById(ref.taskPath).empty()) {
        return stubNodeId(ref.module);
      }
      return ref.taskPath;
    case "stub":
      return stubNodeId(ref.module);
    case "module-edge":
      return moduleEdgeId(ref.fromModule, ref.toModule);
    case "task-edge":
      return taskEdgeId(ref.from, ref.to, ref.edgeType);
    case "diff-module":
    case "diff-task":
      return null;
  }
}

export function zoomStep(cy: cytoscape.Core | null, factor: number): void {
  if (!cy) return;
  const level = factor > 1 ? Math.min(3.5, cy.zoom() * factor) : Math.max(0.12, cy.zoom() * factor);
  cy.zoom({ level, renderedPosition: { x: cy.width() / 2, y: cy.height() / 2 } });
}

const MAX_LOCATE_ZOOM = 1.35;

export function isValidViewport(vp: { zoom: number; pan: { x: number; y: number } } | null): boolean {
  return (
    vp != null &&
    Number.isFinite(vp.zoom) &&
    vp.zoom >= 0.1 &&
    vp.zoom <= 4 &&
    Number.isFinite(vp.pan.x) &&
    Number.isFinite(vp.pan.y)
  );
}

export function applySettledViewport(
  cy: cytoscape.Core,
  savedViewport: { zoom: number; pan: { x: number; y: number } } | null,
  explicitRelayout: boolean,
  pendingLocateTargetId: string | null
): void {
  if (pendingLocateTargetId !== null) {
    locateElement(cy, pendingLocateTargetId);
  } else if (savedViewport && isValidViewport(savedViewport) && !explicitRelayout) {
    cy.viewport({ zoom: savedViewport.zoom, pan: savedViewport.pan });
  } else {
    cy.fit(cy.elements(), 44);
  }
}

export function locateElement(cy: cytoscape.Core | null, selId: string | null): void {
  if (!cy || cy.width() < 20 || cy.height() < 20) return;
  cy.stop();
  const target = selId ? cy.getElementById(selId) : cy.$(cyClass(CY_CLASSES.SELECTED));
  if (target.nonempty()) {
    // Fit target with immediate neighborhood so single nodes never blow up pinned to a corner.
    const focusSet =
      target.group() === "nodes" ? target.union(target.closedNeighborhood()) : target.union(target.connectedNodes());
    cy.fit(focusSet, 64);
    if (cy.zoom() > MAX_LOCATE_ZOOM) {
      cy.zoom(MAX_LOCATE_ZOOM);
      cy.center(target);
    }
  } else if (cy.elements().nonempty()) {
    cy.fit(cy.elements(), 44);
    if (cy.zoom() > MAX_LOCATE_ZOOM) cy.zoom(MAX_LOCATE_ZOOM);
  }
}

function resolveNodeRef(runId: string, data: Record<string, unknown>): EntityRef | null {
  const kind = data[CY_DATA_KEYS.KIND] as string;
  if (kind === CY_NODE_KINDS.MODULE && data[CY_DATA_KEYS.MODULE_PATH]) {
    return { runId, kind: "module", module: String(data[CY_DATA_KEYS.MODULE_PATH]) };
  }
  if (kind === CY_NODE_KINDS.TASK && data[CY_DATA_KEYS.TASK_PATH]) {
    return {
      runId,
      kind: "task",
      taskPath: String(data[CY_DATA_KEYS.TASK_PATH]),
      module: String(data[CY_DATA_KEYS.MODULE_PATH] ?? ":")
    };
  }
  if (kind === CY_NODE_KINDS.STUB && data[CY_DATA_KEYS.MODULE_PATH]) {
    return {
      runId,
      kind: "stub",
      module: String(data[CY_DATA_KEYS.MODULE_PATH]),
      focusModule: String(data[CY_DATA_KEYS.FOCUS_MODULE] ?? ":")
    };
  }
  return null;
}

export function bindCytoscapeEvents(
  cy: cytoscape.Core,
  runIdRef: { current: string },
  handlersRef: { current: CanvasEventHandlers },
  setHover: (hover: { data: GraphHoverData; x: number; y: number } | null) => void
): void {
  cy.on("tap", (event) => {
    if (event.target === cy) handlersRef.current.onTapBackground();
  });

  cy.on("tap", "node", (event) => {
    const runId = runIdRef.current;
    if (!runId) return;
    const ref = resolveNodeRef(runId, event.target.data() as Record<string, unknown>);
    if (ref) handlersRef.current.onSelectRef(ref);
  });

  cy.on("dbltap", "node", (event) => {
    const data = event.target.data() as Record<string, unknown>;
    const kind = data[CY_DATA_KEYS.KIND] as string;
    if (kind === CY_NODE_KINDS.NAMESPACE && data[CY_DATA_KEYS.NAMESPACE]) {
      handlersRef.current.onToggleNamespace(String(data[CY_DATA_KEYS.NAMESPACE]));
      return;
    }
    if ((kind === CY_NODE_KINDS.MODULE || kind === CY_NODE_KINDS.STUB) && data[CY_DATA_KEYS.MODULE_PATH]) {
      handlersRef.current.onDrillModule(String(data[CY_DATA_KEYS.MODULE_PATH]));
    }
  });

  cy.on("tap", "edge", (event) => {
    const data = event.target.data() as Record<string, unknown>;
    const runId = runIdRef.current;
    if (!runId) return;
    if (data[CY_DATA_KEYS.COUPLING]) {
      const c = data[CY_DATA_KEYS.COUPLING] as ModuleCouplingSummary;
      handlersRef.current.onSelectRef({
        runId,
        kind: "module-edge",
        fromModule: c.fromModule,
        toModule: c.toModule
      });
    } else if (data[CY_DATA_KEYS.BRIDGE]) {
      const b = data[CY_DATA_KEYS.BRIDGE] as UiTaskEdgeBridge;
      handlersRef.current.onSelectRef({
        runId,
        kind: "task-edge",
        from: b.from,
        to: b.to,
        edgeType: b.type
      });
    }
  });

  cy.on("cxttap", "node", (event) => {
    const nativeEvt = event.originalEvent as MouseEvent | undefined;
    if (nativeEvt) nativeEvt.preventDefault();
    const runId = runIdRef.current;
    if (!runId || !handlersRef.current.onContextMenuNode) return;
    const data = event.target.data() as Record<string, unknown>;
    const rect = cy.container()?.getBoundingClientRect();
    const x = nativeEvt?.clientX ?? (rect?.left ?? 0) + event.renderedPosition.x;
    const y = nativeEvt?.clientY ?? (rect?.top ?? 0) + event.renderedPosition.y;
    if (data[CY_DATA_KEYS.KIND] === CY_NODE_KINDS.NAMESPACE && data[CY_DATA_KEYS.NAMESPACE]) {
      handlersRef.current.onContextMenuNode({
        x,
        y,
        ref: null,
        namespace: {
          ns: String(data[CY_DATA_KEYS.NAMESPACE]),
          collapsed: Boolean(data[CY_DATA_KEYS.IS_COLLAPSED_NS])
        }
      });
      return;
    }
    const ref = resolveNodeRef(runId, data);
    if (!ref) return;
    handlersRef.current.onContextMenuNode({ x, y, ref });
  });

  // Only switch connected edges on actual drag, never on plain click (grab fires on mousedown).
  cy.on("drag", "node", (event) => {
    const node = event.target as cytoscape.NodeSingular;
    const edges = node.isParent() ? node.descendants().connectedEdges() : node.connectedEdges();
    edges.not(cyClass(CY_CLASSES.DRAGGED_EDGE)).addClass(CY_CLASSES.DRAGGED_EDGE);
  });

  // Hover NEVER dims unrelated elements — subtle accent + hover card only
  cy.on("mouseover", "node, edge", (event) => {
    cy.elements().removeClass(CY_CLASSES.HOVER_ACCENT);
    event.target.addClass(CY_CLASSES.HOVER_ACCENT);
    const card = event.target.data(CY_DATA_KEYS.HOVER_CARD) as GraphHoverData | undefined;
    if (card) setHover({ data: card, x: event.renderedPosition.x, y: event.renderedPosition.y });
  });

  cy.on("mousemove", "node, edge", (event) => {
    const card = event.target.data(CY_DATA_KEYS.HOVER_CARD) as GraphHoverData | undefined;
    if (card) setHover({ data: card, x: event.renderedPosition.x, y: event.renderedPosition.y });
  });

  cy.on("mouseout", "node, edge", () => {
    cy.elements().removeClass(CY_CLASSES.HOVER_ACCENT);
    setHover(null);
  });

  cy.on("viewport", () => {
    if (cy.width() < 20 || cy.height() < 20) return;
    const zoom = cy.zoom();
    const pan = cy.pan();
    if (!Number.isFinite(zoom) || !Number.isFinite(pan.x) || !Number.isFinite(pan.y)) return;
    handlersRef.current.onViewportChange({ zoom, pan });
  });
}
