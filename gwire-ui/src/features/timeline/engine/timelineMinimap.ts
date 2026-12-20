import type { TimelineItem, TimelineLayout } from "./lanePacker";
import type { TimelinePalette } from "./timelinePalette";
import {
  MIN_BAR_WIDTH_PX,
  TIMELINE_AXIS_HEIGHT,
  TIMELINE_LANE_HEIGHT,
  type TimelineCamera
} from "./timelineRenderer";

export function drawMinimapCanvas(
  ctx: CanvasRenderingContext2D,
  width: number,
  height: number,
  layout: TimelineLayout,
  camera: TimelineCamera,
  palette: TimelinePalette
): void {
  ctx.fillStyle = palette.minimapBg;
  ctx.fillRect(0, 0, width, height);

  const buckets = 160;
  const counts = new Float32Array(buckets);
  const total = layout.totalDurationMs;
  for (const lane of layout.lanes) {
    for (const item of lane.items) {
      const b0 = Math.max(0, Math.min(buckets - 1, Math.floor((item.startMs / total) * buckets)));
      const b1 = Math.max(b0, Math.min(buckets - 1, Math.floor((item.endMs / total) * buckets)));
      for (let b = b0; b <= b1; b++) counts[b] += 1;
    }
  }

  let maxCount = 1;
  for (let b = 0; b < buckets; b++) {
    if (counts[b] > maxCount) maxCount = counts[b];
  }
  const barW = width / buckets;
  ctx.fillStyle = palette.minimapDensity;
  for (let b = 0; b < buckets; b++) {
    if (counts[b] === 0) continue;
    const h = Math.max(2, (counts[b] / maxCount) * (height - 6));
    ctx.fillRect(b * barW, height - 3 - h, Math.max(1, barW - 0.5), h);
  }

  const vx0 = (camera.viewStartMs / total) * width;
  const vx1 = (camera.viewEndMs / total) * width;
  const vw = Math.max(6, vx1 - vx0);
  ctx.fillStyle = palette.minimapBrushFill;
  ctx.fillRect(vx0, 1, vw, height - 2);
  ctx.strokeStyle = palette.minimapBrushStroke;
  ctx.lineWidth = 1.5;
  ctx.strokeRect(vx0 + 0.5, 1, vw - 1, height - 2);
}

export function hitTestTimeline(
  x: number,
  y: number,
  width: number,
  layout: TimelineLayout,
  camera: TimelineCamera
): TimelineItem | null {
  const gutter = layout.leftGutterWidth;
  if (x < gutter || y < TIMELINE_AXIS_HEIGHT) return null;
  const laneIdx = Math.floor((y - TIMELINE_AXIS_HEIGHT + camera.scrollY) / TIMELINE_LANE_HEIGHT);
  if (laneIdx < 0 || laneIdx >= layout.lanes.length) return null;

  const contentWidth = Math.max(40, width - gutter);
  const spanMs = Math.max(1, camera.viewEndMs - camera.viewStartMs);
  const msPerPx = spanMs / contentWidth;
  const clickMs = camera.viewStartMs + (x - gutter) * msPerPx;
  const minHitTolMs = MIN_BAR_WIDTH_PX * msPerPx;

  const items = layout.lanes[laneIdx].items;
  let lo = 0;
  let hi = items.length - 1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    const item = items[mid];
    const effectiveEnd = Math.max(item.endMs, item.startMs + minHitTolMs);
    if (clickMs < item.startMs) hi = mid - 1;
    else if (clickMs > effectiveEnd) lo = mid + 1;
    else return item;
  }
  return null;
}
