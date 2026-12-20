import {
  useCallback,
  useRef,
  type MutableRefObject,
  type MouseEvent as ReactMouseEvent,
  type WheelEvent as ReactWheelEvent
} from "react";
import type { TimelineItem, TimelineLayout } from "../engine/lanePacker";
import { hitTestTimeline } from "../engine/timelineMinimap";
import {
  TIMELINE_AXIS_HEIGHT,
  TIMELINE_LANE_HEIGHT,
  type TimelineCamera
} from "../engine/timelineRenderer";

interface UseTimelineInteractionArgs {
  layout: TimelineLayout;
  cameraRef: MutableRefObject<TimelineCamera>;
  sizeRef: MutableRefObject<{ width: number; height: number }>;
  scheduleDraw: () => void;
  onHoverChange: (hover: { item: TimelineItem; x: number; y: number } | null) => void;
  onSelectItem: (item: TimelineItem | null) => void;
}

export function useTimelineInteraction({
  layout,
  cameraRef,
  sizeRef,
  scheduleDraw,
  onHoverChange,
  onSelectItem
}: UseTimelineInteractionArgs) {
  const dragRef = useRef<{
    startX: number;
    startY: number;
    origStartMs: number;
    origEndMs: number;
    origScrollY: number;
    moved: boolean;
  } | null>(null);

  const clampCamera = useCallback(
    (startMs: number, endMs: number, scrollY: number) => {
      const total = layout.totalDurationMs;
      const span = Math.max(1, Math.min(total, endMs - startMs));
      const clampedStart = Math.max(0, Math.min(total - span, startMs));
      const maxScroll = Math.max(
        0,
        layout.lanes.length * TIMELINE_LANE_HEIGHT - (sizeRef.current.height - TIMELINE_AXIS_HEIGHT)
      );
      cameraRef.current = {
        viewStartMs: clampedStart,
        viewEndMs: clampedStart + span,
        scrollY: Math.max(0, Math.min(maxScroll, scrollY))
      };
    },
    [layout, cameraRef, sizeRef]
  );

  const handleWheel = (e: ReactWheelEvent<HTMLCanvasElement>) => {
    e.preventDefault();
    const rect = e.currentTarget.getBoundingClientRect();
    const gutter = layout.leftGutterWidth;
    const contentWidth = Math.max(40, sizeRef.current.width - gutter);
    const localX = Math.max(0, e.clientX - rect.left - gutter);
    const ratio = Math.max(0, Math.min(1, localX / contentWidth));

    const cam = cameraRef.current;
    const span = cam.viewEndMs - cam.viewStartMs;
    if (e.shiftKey) {
      clampCamera(cam.viewStartMs, cam.viewEndMs, cam.scrollY + e.deltaY);
    } else {
      const factor = e.deltaY > 0 ? 1.18 : 0.85;
      const nextSpan = Math.max(1, Math.min(layout.totalDurationMs, span * factor));
      const anchorMs = cam.viewStartMs + span * ratio;
      clampCamera(anchorMs - nextSpan * ratio, anchorMs + nextSpan * (1 - ratio), cam.scrollY);
    }
    scheduleDraw();
  };

  const handleMainMouseDown = (e: ReactMouseEvent<HTMLCanvasElement>) => {
    const cam = cameraRef.current;
    dragRef.current = {
      startX: e.clientX,
      startY: e.clientY,
      origStartMs: cam.viewStartMs,
      origEndMs: cam.viewEndMs,
      origScrollY: cam.scrollY,
      moved: false
    };
  };

  const handleMainMouseMove = (e: ReactMouseEvent<HTMLCanvasElement>) => {
    const drag = dragRef.current;
    const rect = e.currentTarget.getBoundingClientRect();
    if (drag) {
      const dx = e.clientX - drag.startX;
      const dy = e.clientY - drag.startY;
      if (Math.abs(dx) > 3 || Math.abs(dy) > 3) drag.moved = true;
      const contentWidth = Math.max(40, sizeRef.current.width - layout.leftGutterWidth);
      const span = drag.origEndMs - drag.origStartMs;
      const deltaMs = (-dx / contentWidth) * span;
      clampCamera(drag.origStartMs + deltaMs, drag.origEndMs + deltaMs, drag.origScrollY - dy);
      scheduleDraw();
      return;
    }
    const hit = hitTestTimeline(
      e.clientX - rect.left,
      e.clientY - rect.top,
      sizeRef.current.width,
      layout,
      cameraRef.current
    );
    onHoverChange(hit ? { item: hit, x: e.clientX, y: e.clientY } : null);
  };

  const handleMainMouseUp = (e: ReactMouseEvent<HTMLCanvasElement>) => {
    const drag = dragRef.current;
    dragRef.current = null;
    if (drag?.moved) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const hit = hitTestTimeline(
      e.clientX - rect.left,
      e.clientY - rect.top,
      sizeRef.current.width,
      layout,
      cameraRef.current
    );
    onSelectItem(hit);
  };

  const handleMinimapMouseDown = (e: ReactMouseEvent<HTMLCanvasElement>) => {
    const rect = e.currentTarget.getBoundingClientRect();
    const ratio = Math.max(0, Math.min(1, (e.clientX - rect.left) / Math.max(1, rect.width)));
    const cam = cameraRef.current;
    const span = cam.viewEndMs - cam.viewStartMs;
    const center = ratio * layout.totalDurationMs;
    clampCamera(center - span / 2, center + span / 2, cam.scrollY);
    scheduleDraw();
  };

  const handleMouseLeave = () => {
    dragRef.current = null;
    onHoverChange(null);
  };

  return {
    clampCamera,
    handleWheel,
    handleMainMouseDown,
    handleMainMouseMove,
    handleMainMouseUp,
    handleMinimapMouseDown,
    handleMouseLeave
  };
}
