import {
  forwardRef,
  useCallback,
  useEffect,
  useImperativeHandle,
  useRef,
  useState
} from "react";
import { usePrefsStore } from "@/store/prefsStore";
import type { CriticalPathNode } from "@/types";
import type { TimelineItem, TimelineLayout } from "../engine/lanePacker";
import { drawMinimapCanvas } from "../engine/timelineMinimap";
import { getTimelinePalette } from "../engine/timelinePalette";
import {
  drawTimelineCanvas,
  TIMELINE_AXIS_HEIGHT,
  TIMELINE_LANE_HEIGHT,
  type TimelineCamera
} from "../engine/timelineRenderer";
import { TimelineTooltip } from "./TimelineTooltip";
import { useTimelineInteraction } from "./useTimelineInteraction";

export interface TimelineCanvasHandle {
  resetZoom: () => void;
  focusTask: (taskPath: string) => void;
}

interface TimelineCanvasProps {
  layout: TimelineLayout;
  selectedTaskPath: string | null;
  highlightCriticalPath: boolean;
  criticalNodes: CriticalPathNode[];
  onSelectItem: (item: TimelineItem | null) => void;
}

export const TimelineCanvas = forwardRef<TimelineCanvasHandle, TimelineCanvasProps>(
  function TimelineCanvas(
    { layout, selectedTaskPath, highlightCriticalPath, criticalNodes, onSelectItem },
    ref
  ) {
    const resolvedTheme = usePrefsStore((s) => s.resolvedTheme);
    const palette = getTimelinePalette(resolvedTheme);

    const containerRef = useRef<HTMLDivElement>(null);
    const mainCanvasRef = useRef<HTMLCanvasElement>(null);
    const minimapCanvasRef = useRef<HTMLCanvasElement>(null);
    const cameraRef = useRef<TimelineCamera>({
      viewStartMs: 0,
      viewEndMs: layout.totalDurationMs,
      scrollY: 0
    });
    const sizeRef = useRef<{ width: number; height: number }>({ width: 0, height: 0 });
    const rafIdRef = useRef<number | null>(null);

    const [hoverState, setHoverState] = useState<{
      item: TimelineItem;
      x: number;
      y: number;
    } | null>(null);

    const renderStateRef = useRef({
      layout,
      selectedTaskPath,
      hoveredId: hoverState?.item.id ?? null,
      highlightCriticalPath,
      criticalNodes,
      palette
    });
    renderStateRef.current = {
      layout,
      selectedTaskPath,
      hoveredId: hoverState?.item.id ?? null,
      highlightCriticalPath,
      criticalNodes,
      palette
    };

    const drawNow = useCallback(() => {
      const { width, height } = sizeRef.current;
      if (width < 2 || height < 2) return;
      const rs = renderStateRef.current;
      const dpr = window.devicePixelRatio || 1;
      const mainCanvas = mainCanvasRef.current;
      const miniCanvas = minimapCanvasRef.current;
      if (mainCanvas) {
        const ctx = mainCanvas.getContext("2d");
        if (ctx) {
          ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
          drawTimelineCanvas(
            ctx,
            width,
            height,
            rs.layout,
            cameraRef.current,
            {
              selectedTaskPath: rs.selectedTaskPath,
              hoveredId: rs.hoveredId,
              highlightCriticalPath: rs.highlightCriticalPath,
              criticalNodes: rs.criticalNodes
            },
            rs.palette
          );
        }
      }
      if (miniCanvas) {
        const ctx = miniCanvas.getContext("2d");
        if (ctx) {
          ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
          drawMinimapCanvas(ctx, width, 36, rs.layout, cameraRef.current, rs.palette);
        }
      }
    }, []);

    const scheduleDraw = useCallback(() => {
      if (rafIdRef.current !== null) return;
      rafIdRef.current = window.requestAnimationFrame(() => {
        rafIdRef.current = null;
        drawNow();
      });
    }, [drawNow]);

    const interaction = useTimelineInteraction({
      layout,
      cameraRef,
      sizeRef,
      scheduleDraw,
      onHoverChange: setHoverState,
      onSelectItem
    });

    useEffect(() => {
      cameraRef.current = {
        viewStartMs: 0,
        viewEndMs: layout.totalDurationMs,
        scrollY: 0
      };
      drawNow();
    }, [layout.totalDurationMs, drawNow]);

    useEffect(() => {
      scheduleDraw();
    }, [layout, selectedTaskPath, hoverState?.item.id, highlightCriticalPath, criticalNodes, palette, scheduleDraw]);

    // Decoupled from hover/render state so resizing the buffer only happens when dimensions change
    // and immediately repaints in the same frame (setting canvas.width/height clears the buffer).
    useEffect(() => {
      const el = containerRef.current;
      if (!el) return;
      const syncSize = () => {
        const rect = el.getBoundingClientRect();
        if (rect.width < 2 || rect.height < 40) return;
        const width = Math.floor(rect.width);
        const height = Math.floor(rect.height - 36);
        sizeRef.current = { width, height };
        const dpr = window.devicePixelRatio || 1;

        for (const [canvas, h] of [
          [mainCanvasRef.current, height],
          [minimapCanvasRef.current, 36]
        ] as const) {
          if (!canvas) continue;
          const nextW = Math.floor(width * dpr);
          const nextH = Math.floor(h * dpr);
          if (canvas.width !== nextW) canvas.width = nextW;
          if (canvas.height !== nextH) canvas.height = nextH;
          canvas.style.width = `${width}px`;
          canvas.style.height = `${h}px`;
        }
        drawNow();
      };
      syncSize();
      const observer = new ResizeObserver(syncSize);
      observer.observe(el);
      return () => {
        observer.disconnect();
        if (rafIdRef.current !== null) {
          window.cancelAnimationFrame(rafIdRef.current);
          rafIdRef.current = null;
        }
      };
    }, [drawNow]);

    useImperativeHandle(
      ref,
      () => ({
        resetZoom: () => {
          interaction.clampCamera(0, layout.totalDurationMs, 0);
          scheduleDraw();
        },
        focusTask: (taskPath: string) => {
          const item = layout.itemByTaskPath.get(taskPath);
          if (!item) return;
          const pad = Math.max(25, (item.endMs - item.startMs) * 2.5);
          const itemY = item.laneIndex * TIMELINE_LANE_HEIGHT;
          const viewH = sizeRef.current.height - TIMELINE_AXIS_HEIGHT;
          interaction.clampCamera(item.startMs - pad, item.endMs + pad, itemY - viewH / 2);
          onSelectItem(item);
          scheduleDraw();
        }
      }),
      [layout, interaction, scheduleDraw, onSelectItem]
    );

    return (
      <div ref={containerRef} className="relative flex h-full w-full flex-col overflow-hidden select-none">
        <canvas
          ref={minimapCanvasRef}
          onMouseDown={interaction.handleMinimapMouseDown}
          className="h-9 w-full shrink-0 cursor-pointer border-b border-(--border)"
        />
        <canvas
          ref={mainCanvasRef}
          onWheel={interaction.handleWheel}
          onMouseDown={interaction.handleMainMouseDown}
          onMouseMove={interaction.handleMainMouseMove}
          onMouseUp={interaction.handleMainMouseUp}
          onMouseLeave={interaction.handleMouseLeave}
          className="min-h-0 flex-1 cursor-grab active:cursor-grabbing"
        />
        {hoverState && (
          <TimelineTooltip
            item={hoverState.item}
            x={hoverState.x}
            y={hoverState.y}
            isCriticalPath={highlightCriticalPath && layout.criticalTaskSet.has(hoverState.item.taskPath)}
          />
        )}
      </div>
    );
  }
);
