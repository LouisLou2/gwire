import { formatDurationMs } from "@/lib/utils";
import type { CriticalPathNode } from "@/types";
import { TASK_OUTCOMES } from "@/types";
import type { TimelineLayout } from "./lanePacker";
import type { TimelinePalette } from "./timelinePalette";

export const TIMELINE_AXIS_HEIGHT = 24;
export const TIMELINE_LANE_HEIGHT = 24;
export const TIMELINE_BAR_HEIGHT = 17;
export const MIN_BAR_WIDTH_PX = 2;

export interface TimelineCamera {
  viewStartMs: number;
  viewEndMs: number;
  scrollY: number;
}

export interface TimelineRenderState {
  selectedTaskPath: string | null;
  hoveredId: string | null;
  highlightCriticalPath: boolean;
  criticalNodes: CriticalPathNode[];
}

const NICE_STEPS = [1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000, 30000, 60000];

function pickTickStep(spanMs: number, contentWidth: number): number {
  const targetTicks = Math.max(2, Math.floor(contentWidth / 95));
  const rawStep = spanMs / targetTicks;
  for (const step of NICE_STEPS) {
    if (step >= rawStep) return step;
  }
  return Math.ceil(rawStep / 60000) * 60000;
}

export function drawTimelineCanvas(
  ctx: CanvasRenderingContext2D,
  width: number,
  height: number,
  layout: TimelineLayout,
  camera: TimelineCamera,
  state: TimelineRenderState,
  palette: TimelinePalette
): void {
  const gutter = layout.leftGutterWidth;
  const contentWidth = Math.max(40, width - gutter);
  const spanMs = Math.max(1, camera.viewEndMs - camera.viewStartMs);
  const pxPerMs = contentWidth / spanMs;
  const toX = (ms: number) => gutter + (ms - camera.viewStartMs) * pxPerMs;

  ctx.fillStyle = palette.bgCanvas;
  ctx.fillRect(0, 0, width, height);

  // Module bands background
  if (layout.bands.length > 0) {
    layout.bands.forEach((band, idx) => {
      if (idx % 2 === 1) {
        const y0 = TIMELINE_AXIS_HEIGHT + band.startLane * TIMELINE_LANE_HEIGHT - camera.scrollY;
        const h = band.laneCount * TIMELINE_LANE_HEIGHT;
        if (y0 + h >= TIMELINE_AXIS_HEIGHT && y0 <= height) {
          ctx.fillStyle = palette.bgBandAlt;
          ctx.fillRect(gutter, Math.max(TIMELINE_AXIS_HEIGHT, y0), contentWidth, h);
        }
      }
    });
  }

  // Vertical time grid lines
  const stepMs = pickTickStep(spanMs, contentWidth);
  const firstTick = Math.ceil(camera.viewStartMs / stepMs) * stepMs;
  ctx.strokeStyle = palette.gridLine;
  ctx.lineWidth = 1;
  ctx.beginPath();
  for (let tick = firstTick; tick <= camera.viewEndMs; tick += stepMs) {
    const x = Math.round(toX(tick)) + 0.5;
    if (x < gutter || x > width) continue;
    ctx.moveTo(x, TIMELINE_AXIS_HEIGHT);
    ctx.lineTo(x, height);
  }
  ctx.stroke();

  // Visible lanes & task bars (clipped below axis & right of gutter)
  ctx.save();
  ctx.beginPath();
  ctx.rect(gutter, TIMELINE_AXIS_HEIGHT, contentWidth, Math.max(0, height - TIMELINE_AXIS_HEIGHT));
  ctx.clip();

  const startLane = Math.max(0, Math.floor(camera.scrollY / TIMELINE_LANE_HEIGHT));
  const endLane = Math.min(
    layout.lanes.length - 1,
    Math.ceil((camera.scrollY + height - TIMELINE_AXIS_HEIGHT) / TIMELINE_LANE_HEIGHT)
  );

  ctx.font = "11px ui-monospace, SFMono-Regular, Menlo, monospace";
  ctx.textBaseline = "middle";

  for (let li = startLane; li <= endLane; li++) {
    const lane = layout.lanes[li];
    const y = TIMELINE_AXIS_HEIGHT + li * TIMELINE_LANE_HEIGHT - camera.scrollY + 3;
    for (const item of lane.items) {
      if (item.endMs < camera.viewStartMs || item.startMs > camera.viewEndMs) continue;
      const rawX = toX(item.startMs);
      const rawW = (item.endMs - item.startMs) * pxPerMs;
      const x = Math.max(gutter - 2, rawX);
      const w = Math.max(MIN_BAR_WIDTH_PX, rawW - Math.max(0, x - rawX));
      const color = palette.outcomes[item.outcome];

      ctx.fillStyle = color.fill;
      ctx.fillRect(x, y, w, TIMELINE_BAR_HEIGHT);

      const isCrit = state.highlightCriticalPath && layout.criticalTaskSet.has(item.taskPath);
      const isSelected = state.selectedTaskPath === item.taskPath;
      const isHovered = state.hoveredId === item.id;

      if (isSelected || isCrit || isHovered) {
        ctx.strokeStyle = isSelected
          ? palette.selectedStroke
          : isCrit
            ? palette.criticalStroke
            : palette.hoverStroke;
        ctx.lineWidth = isSelected ? 2 : isCrit ? 1.75 : 1.25;
        ctx.strokeRect(x + 0.5, y + 0.5, Math.max(1, w - 1), TIMELINE_BAR_HEIGHT - 1);
      }

      if (w >= 44) {
        const isMuted =
          item.outcome === TASK_OUTCOMES.UP_TO_DATE ||
          item.outcome === TASK_OUTCOMES.NO_SOURCE ||
          item.outcome === TASK_OUTCOMES.SKIPPED;
        ctx.fillStyle = isMuted ? palette.barTextMuted : palette.barTextLight;
        ctx.save();
        ctx.beginPath();
        ctx.rect(x + 3, y, w - 6, TIMELINE_BAR_HEIGHT);
        ctx.clip();
        ctx.fillText(item.label, x + 4, y + TIMELINE_BAR_HEIGHT / 2 + 0.5);
        ctx.restore();
      }
    }
  }

  // Optional Runtime Critical Path causal overlay arcs
  if (state.highlightCriticalPath && state.criticalNodes.length > 1) {
    ctx.strokeStyle = palette.criticalArc;
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    for (let i = 0; i < state.criticalNodes.length - 1; i++) {
      const a = layout.itemByTaskPath.get(state.criticalNodes[i].taskPath);
      const b = layout.itemByTaskPath.get(state.criticalNodes[i + 1].taskPath);
      if (!a || !b) continue;
      const ax = toX(a.endMs);
      const ay = TIMELINE_AXIS_HEIGHT + a.laneIndex * TIMELINE_LANE_HEIGHT - camera.scrollY + 3 + TIMELINE_BAR_HEIGHT / 2;
      const bx = toX(b.startMs);
      const by = TIMELINE_AXIS_HEIGHT + b.laneIndex * TIMELINE_LANE_HEIGHT - camera.scrollY + 3 + TIMELINE_BAR_HEIGHT / 2;
      const midX = (ax + bx) / 2;
      ctx.moveTo(ax, ay);
      ctx.bezierCurveTo(midX, ay, midX, by, bx, by);
    }
    ctx.stroke();
  }
  ctx.restore();

  // Left module gutter overlay
  if (gutter > 0) {
    ctx.fillStyle = palette.bgGutter;
    ctx.fillRect(0, TIMELINE_AXIS_HEIGHT, gutter, height - TIMELINE_AXIS_HEIGHT);
    ctx.strokeStyle = palette.gridLine;
    ctx.beginPath();
    ctx.moveTo(gutter - 0.5, TIMELINE_AXIS_HEIGHT);
    ctx.lineTo(gutter - 0.5, height);
    ctx.stroke();

    ctx.save();
    ctx.beginPath();
    ctx.rect(0, TIMELINE_AXIS_HEIGHT, gutter - 4, Math.max(0, height - TIMELINE_AXIS_HEIGHT));
    ctx.clip();
    ctx.font = "11px ui-monospace, SFMono-Regular, Menlo, monospace";
    ctx.textBaseline = "middle";
    for (const band of layout.bands) {
      const bandTop = TIMELINE_AXIS_HEIGHT + band.startLane * TIMELINE_LANE_HEIGHT - camera.scrollY;
      const bandBottom = bandTop + band.laneCount * TIMELINE_LANE_HEIGHT;
      if (bandBottom < TIMELINE_AXIS_HEIGHT || bandTop > height) continue;
      ctx.fillStyle = palette.gutterText;
      ctx.fillText(band.label, 8, bandTop + 12);
      ctx.strokeStyle = palette.gridLine;
      ctx.beginPath();
      ctx.moveTo(0, bandBottom + 0.5);
      ctx.lineTo(width, bandBottom + 0.5);
      ctx.stroke();
    }
    ctx.restore();
  }

  // Top sticky time axis ruler
  ctx.fillStyle = palette.axisBg;
  ctx.fillRect(0, 0, width, TIMELINE_AXIS_HEIGHT);
  ctx.strokeStyle = palette.gridLine;
  ctx.beginPath();
  ctx.moveTo(0, TIMELINE_AXIS_HEIGHT - 0.5);
  ctx.lineTo(width, TIMELINE_AXIS_HEIGHT - 0.5);
  ctx.stroke();

  ctx.fillStyle = palette.axisText;
  ctx.font = "11px ui-monospace, SFMono-Regular, Menlo, monospace";
  ctx.textBaseline = "middle";
  for (let tick = firstTick; tick <= camera.viewEndMs; tick += stepMs) {
    const x = toX(tick);
    if (x < gutter || x > width - 20) continue;
    ctx.fillText(formatDurationMs(tick), x + 4, TIMELINE_AXIS_HEIGHT / 2);
  }
}
