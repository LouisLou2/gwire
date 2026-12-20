import { TASK_OUTCOMES, type TaskOutcome } from "@/types";

export interface TimelinePalette {
  bgCanvas: string;
  bgGutter: string;
  bgBandAlt: string;
  gridLine: string;
  axisBg: string;
  axisText: string;
  gutterText: string;
  barTextLight: string;
  barTextMuted: string;
  criticalStroke: string;
  criticalArc: string;
  selectedStroke: string;
  hoverStroke: string;
  minimapBg: string;
  minimapDensity: string;
  minimapBrushFill: string;
  minimapBrushStroke: string;
  outcomes: Record<TaskOutcome | "TRANSFORM", { fill: string; stroke: string }>;
}

const LIGHT_PALETTE: TimelinePalette = {
  bgCanvas: "#fafafa",
  bgGutter: "#f4f4f5",
  bgBandAlt: "#f1f5f9",
  gridLine: "#e4e4e7",
  axisBg: "#f4f4f5",
  axisText: "#52525b",
  gutterText: "#27272a",
  barTextLight: "#ffffff",
  barTextMuted: "#27272a",
  criticalStroke: "#b45309",
  criticalArc: "rgba(217, 119, 6, 0.72)",
  selectedStroke: "#2563eb",
  hoverStroke: "#18181b",
  minimapBg: "#f4f4f5",
  minimapDensity: "#a1a1aa",
  minimapBrushFill: "rgba(59, 130, 246, 0.14)",
  minimapBrushStroke: "#2563eb",
  outcomes: {
    [TASK_OUTCOMES.EXECUTED]: { fill: "#d97706", stroke: "#b45309" },
    [TASK_OUTCOMES.FROM_CACHE]: { fill: "#059669", stroke: "#047857" },
    [TASK_OUTCOMES.UP_TO_DATE]: { fill: "#94a3b8", stroke: "#64748b" },
    [TASK_OUTCOMES.NO_SOURCE]: { fill: "#d4d4d8", stroke: "#a1a1aa" },
    [TASK_OUTCOMES.SKIPPED]: { fill: "#e4e4e7", stroke: "#a1a1aa" },
    [TASK_OUTCOMES.FAILED]: { fill: "#e11d48", stroke: "#be123c" },
    TRANSFORM: { fill: "#0284c7", stroke: "#0369a1" }
  }
};

const DARK_PALETTE: TimelinePalette = {
  bgCanvas: "#09090b",
  bgGutter: "#18181b",
  bgBandAlt: "#111114",
  gridLine: "#27272a",
  axisBg: "#18181b",
  axisText: "#a1a1aa",
  gutterText: "#e4e4e7",
  barTextLight: "#ffffff",
  barTextMuted: "#e4e4e7",
  criticalStroke: "#fbbf24",
  criticalArc: "rgba(251, 191, 36, 0.78)",
  selectedStroke: "#60a5fa",
  hoverStroke: "#fafafa",
  minimapBg: "#18181b",
  minimapDensity: "#52525b",
  minimapBrushFill: "rgba(96, 165, 250, 0.18)",
  minimapBrushStroke: "#60a5fa",
  outcomes: {
    [TASK_OUTCOMES.EXECUTED]: { fill: "#d97706", stroke: "#f59e0b" },
    [TASK_OUTCOMES.FROM_CACHE]: { fill: "#059669", stroke: "#10b981" },
    [TASK_OUTCOMES.UP_TO_DATE]: { fill: "#52525b", stroke: "#71717a" },
    [TASK_OUTCOMES.NO_SOURCE]: { fill: "#3f3f46", stroke: "#52525b" },
    [TASK_OUTCOMES.SKIPPED]: { fill: "#27272a", stroke: "#52525b" },
    [TASK_OUTCOMES.FAILED]: { fill: "#e11d48", stroke: "#f43f5e" },
    TRANSFORM: { fill: "#0284c7", stroke: "#38bdf8" }
  }
};

export function getTimelinePalette(theme: "light" | "dark"): TimelinePalette {
  return theme === "dark" ? DARK_PALETTE : LIGHT_PALETTE;
}
