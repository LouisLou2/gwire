let measureCtx: CanvasRenderingContext2D | null | undefined;

function getMeasureContext(): CanvasRenderingContext2D | null {
  if (measureCtx !== undefined) return measureCtx;
  if (typeof document === "undefined") {
    measureCtx = null;
    return null;
  }
  const canvas = document.createElement("canvas");
  measureCtx = canvas.getContext("2d");
  return measureCtx;
}

export interface NodeMeasureOptions {
  label: string;
  fontScale: number;
  badgeCount?: number;
  extraWidth?: number;
  extraHeight?: number;
  minWidth?: number;
  maxWidth?: number;
}

/**
 * Measures node card dimensions calibrated to the active UI `fontScale` (`80..150`)
 * using a cached offscreen 2D canvas before submitting graphs to ELK.
 */
export function measureNodeCard({
  label,
  fontScale,
  badgeCount = 0,
  extraWidth = 0,
  extraHeight = 0,
  minWidth = 96,
  maxWidth = 280
}: NodeMeasureOptions): { width: number; height: number } {
  const scaleFactor = Math.max(0.8, Math.min(1.5, fontScale / 100));
  const fontPx = Number((13 * scaleFactor).toFixed(1));
  const ctx = getMeasureContext();

  let textWidth: number;
  if (ctx) {
    ctx.font = `500 ${fontPx}px ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace`;
    textWidth = ctx.measureText(label).width;
  } else {
    textWidth = label.length * fontPx * 0.62;
  }

  const horizontalPadding = Math.round(28 * scaleFactor);
  const badgeAllowance = badgeCount > 0 ? Math.round(badgeCount * 22 * scaleFactor) : 0;
  const rawWidth = Math.ceil(textWidth + horizontalPadding + badgeAllowance + extraWidth);
  const scaledMin = Math.round(minWidth * scaleFactor);
  const scaledMax = Math.round(maxWidth * scaleFactor);
  const width = Math.max(scaledMin, Math.min(scaledMax, rawWidth));
  const height = Math.round((badgeCount > 0 ? 44 : 36) * scaleFactor + extraHeight);
  return { width, height };
}
