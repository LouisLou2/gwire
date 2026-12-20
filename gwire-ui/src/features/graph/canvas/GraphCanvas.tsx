import { forwardRef, memo, useEffect, useImperativeHandle, useRef, useState } from "react";
import cytoscape from "cytoscape";
import { CanvasDirectionLegend, CanvasLayoutStatus } from "./CanvasLegendOverlay";
import {
  applyElkLayoutResult,
  applyFallbackGridLayout,
  cancelTabLayout,
  runElkLayout
} from "@/features/graph/elk/elkClient";
import { buildCytoscapeStyles } from "@/features/graph/theme/graphTheme";
import { GraphHoverCard } from "./GraphHoverCard";
import type { GraphHoverData } from "@/features/graph/builders/graphHelpers";
import { applyBidirectionalHighlight } from "./canvasHighlight";
import {
  applySettledViewport,
  bindCytoscapeEvents,
  locateElement,
  resolveSelectedElementId,
  zoomStep,
  type CanvasContextMenuPayload,
  type CanvasEventHandlers
} from "./canvasEvents";
import type { ViewportSnapshot } from "@/store/tabsStore";
import { DOCUMENT_TAB_KINDS, type DocumentTabKind, type EntityRef, type ExternalNodeMode, type HighlightOverlay, type LayoutDirection } from "@/types";

export interface GraphCanvasHandle {
  zoomIn: () => void;
  zoomOut: () => void;
  fit: () => void;
  locateSelection: () => void;
}

interface GraphCanvasProps {
  tabId: string;
  tabKind: DocumentTabKind;
  runId: string;
  elements: cytoscape.ElementDefinition[];
  layoutKey: string;
  relayoutNonce: number;
  layoutDirection: LayoutDirection;
  resolvedTheme: "light" | "dark";
  fontScale: number;
  selectedRef: EntityRef | null;
  canvasDimmed: boolean;
  externalNodeMode: ExternalNodeMode;
  autoungrabifyLock: boolean;
  highlightOverlay?: HighlightOverlay | null;
  savedViewport: ViewportSnapshot | null;
  locateNonce: number;
  onTapBackground: () => void;
  onSelectRef: (ref: EntityRef) => void;
  onDrillModule: (modulePath: string) => void;
  onToggleNamespace: (ns: string) => void;
  onContextMenuNode?: (payload: CanvasContextMenuPayload) => void;
  onViewportChange: (viewport: ViewportSnapshot) => void;
}

export const GraphCanvas = memo(
  forwardRef<GraphCanvasHandle, GraphCanvasProps>(function GraphCanvas(props, ref) {
    const containerRef = useRef<HTMLDivElement>(null);
    const cyRef = useRef<cytoscape.Core | null>(null);
    const latestRef = useRef({ vp: props.savedViewport, runId: props.runId, sel: props.selectedRef, mode: props.externalNodeMode });
    latestRef.current = { vp: props.savedViewport, runId: props.runId, sel: props.selectedRef, mode: props.externalNodeMode };
    const runIdRef = useRef(props.runId);
    runIdRef.current = props.runId;
    const prevRelayoutNonceRef = useRef(props.relayoutNonce);
    const applyingViewportRef = useRef(false);
    const viewportTimerRef = useRef<number | null>(null);
    const layoutReadyRef = useRef(false);
    const pendingLocateRef = useRef(props.locateNonce > 0);
    const latestLocateNonceRef = useRef(0);

    const handlersRef = useRef<CanvasEventHandlers>({
      onTapBackground: props.onTapBackground,
      onSelectRef: props.onSelectRef,
      onDrillModule: props.onDrillModule,
      onToggleNamespace: props.onToggleNamespace,
      onContextMenuNode: props.onContextMenuNode,
      onViewportChange: props.onViewportChange
    });
    handlersRef.current = {
      onTapBackground: props.onTapBackground,
      onSelectRef: props.onSelectRef,
      onDrillModule: props.onDrillModule,
      onToggleNamespace: props.onToggleNamespace,
      onContextMenuNode: props.onContextMenuNode,
      onViewportChange: (vp) => {
        if (applyingViewportRef.current) return;
        if (viewportTimerRef.current !== null) window.clearTimeout(viewportTimerRef.current);
        viewportTimerRef.current = window.setTimeout(() => props.onViewportChange(vp), 150);
      }
    };

    const [hover, setHover] = useState<{ data: GraphHoverData; x: number; y: number } | null>(null);
    const [layoutPending, setLayoutPending] = useState(false);

    useImperativeHandle(ref, () => ({
      zoomIn: () => zoomStep(cyRef.current, 1.25),
      zoomOut: () => zoomStep(cyRef.current, 0.8),
      fit: () => cyRef.current?.animate({ fit: { eles: cyRef.current.elements(), padding: 44 } }, { duration: 150 }),
      locateSelection: () =>
        locateElement(cyRef.current, resolveSelectedElementId(props.selectedRef, props.externalNodeMode, cyRef.current))
    }));

    useEffect(() => {
      const container = containerRef.current;
      if (!container) return;
      const cy = cytoscape({
        container,
        elements: [],
        style: buildCytoscapeStyles(props.resolvedTheme, props.fontScale),
        wheelSensitivity: 0.25,
        minZoom: 0.1,
        maxZoom: 4
      });
      bindCytoscapeEvents(cy, runIdRef, handlersRef, setHover);
      cyRef.current = cy;
      const resizeObserver = new ResizeObserver(() => {
        if (container.clientWidth > 0 && container.clientHeight > 0) cy.resize();
      });
      resizeObserver.observe(container);
      return () => {
        resizeObserver.disconnect();
        if (viewportTimerRef.current !== null) window.clearTimeout(viewportTimerRef.current);
        cy.destroy();
        cyRef.current = null;
      };
    }, []);

    useEffect(() => {
      cyRef.current?.style().fromJson(buildCytoscapeStyles(props.resolvedTheme, props.fontScale)).update();
    }, [props.resolvedTheme, props.fontScale]);

    useEffect(() => {
      cyRef.current?.autoungrabify(props.autoungrabifyLock);
    }, [props.autoungrabifyLock]);

    useEffect(() => {
      const cy = cyRef.current;
      if (!cy) return;
      setHover(null);
      layoutReadyRef.current = false;
      cy.stop();
      cy.batch(() => {
        cy.elements().remove();
        cy.add(props.elements);
      });
      if (props.elements.length === 0) {
        layoutReadyRef.current = true;
        setLayoutPending(false);
        return;
      }

      let cancelled = false;
      const spinnerTimer = window.setTimeout(() => {
        if (!cancelled) setLayoutPending(true);
      }, 120);

      const finishViewport = () => {
        if (cancelled || cyRef.current !== cy) return;
        const container = containerRef.current;
        if (!container || container.clientWidth < 20 || container.clientHeight < 20) {
          window.requestAnimationFrame(finishViewport);
          return;
        }
        cy.resize();
        layoutReadyRef.current = true;
        const explicitRelayout = props.relayoutNonce !== prevRelayoutNonceRef.current;
        prevRelayoutNonceRef.current = props.relayoutNonce;
        const targetId = pendingLocateRef.current
          ? resolveSelectedElementId(latestRef.current.sel, latestRef.current.mode, cy)
          : null;
        pendingLocateRef.current = false;
        applyingViewportRef.current = true;
        try {
          applySettledViewport(cy, latestRef.current.vp, explicitRelayout, targetId);
        } finally {
          window.setTimeout(() => { applyingViewportRef.current = false; }, 0);
        }
      };

      const isFocusPath = props.tabKind === DOCUMENT_TAB_KINDS.WHY_PATH;
      void runElkLayout(props.tabId, props.elements, props.layoutDirection, props.fontScale, isFocusPath)
        .then((result) => {
          if (cancelled || !result || cyRef.current !== cy) return;
          applyElkLayoutResult(cy, result);
          window.requestAnimationFrame(finishViewport);
        })
        .catch(() => {
          if (cancelled || cyRef.current !== cy) return;
          applyFallbackGridLayout(cy);
          window.requestAnimationFrame(finishViewport);
        })
        .finally(() => {
          window.clearTimeout(spinnerTimer);
          if (!cancelled) setLayoutPending(false);
        });

      return () => {
        cancelled = true;
        window.clearTimeout(spinnerTimer);
        cancelTabLayout(props.tabId);
      };
    }, [props.tabId, props.layoutKey, props.relayoutNonce, props.elements, props.layoutDirection, props.fontScale, props.tabKind]);

    useEffect(() => {
      const cy = cyRef.current;
      if (cy) {
        applyBidirectionalHighlight(cy, props.selectedRef, props.canvasDimmed, props.externalNodeMode, props.tabKind, props.highlightOverlay);
      }
    }, [props.selectedRef, props.canvasDimmed, props.externalNodeMode, props.tabKind, props.highlightOverlay, props.elements]);

    useEffect(() => {
      if (props.locateNonce <= 0 || props.locateNonce === latestLocateNonceRef.current) return;
      latestLocateNonceRef.current = props.locateNonce;
      if (!layoutReadyRef.current) {
        pendingLocateRef.current = true;
        return;
      }
      window.requestAnimationFrame(() => {
        locateElement(cyRef.current, resolveSelectedElementId(props.selectedRef, props.externalNodeMode, cyRef.current));
      });
    }, [props.locateNonce, props.selectedRef, props.externalNodeMode]);

    const showDirectionLegend = Boolean(
      props.selectedRef &&
        props.canvasDimmed &&
        (props.selectedRef.kind === "module" || props.selectedRef.kind === "task" || props.selectedRef.kind === "stub")
    );

    return (
      <div className="relative h-full w-full overflow-hidden bg-(--bg-canvas)">
        <div ref={containerRef} className="h-full w-full" />
        <CanvasDirectionLegend show={showDirectionLegend} />
        <CanvasLayoutStatus pending={layoutPending} empty={props.elements.length === 0} />
        {hover && (
          <GraphHoverCard
            data={hover.data}
            x={hover.x}
            y={hover.y}
            maxWidth={containerRef.current?.clientWidth ?? 800}
            maxHeight={containerRef.current?.clientHeight ?? 600}
          />
        )}
      </div>
    );
  })
);
