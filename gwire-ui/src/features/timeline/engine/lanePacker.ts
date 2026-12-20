import type {
  ExecutionTrace,
  RuntimeCriticalPathReport,
  TaskExecutionSpan,
  TaskOutcome
} from "@/types";
import { TASK_OUTCOMES } from "@/types";

export interface TimelineItem {
  id: string;
  kind: "task" | "transform";
  taskPath: string;
  label: string;
  modulePath: string;
  startMs: number;
  endMs: number;
  durationMs: number;
  outcome: TaskOutcome | "TRANSFORM";
  isIncremental: boolean;
  executionReasons: string[];
  failureMessage?: string | null;
  laneIndex: number;
}

export interface TimelineLane {
  laneIndex: number;
  bandLabel: string | null;
  items: TimelineItem[];
}

export interface TimelineBand {
  label: string;
  startLane: number;
  laneCount: number;
}

export interface TimelineLayout {
  totalDurationMs: number;
  lanes: TimelineLane[];
  bands: TimelineBand[];
  leftGutterWidth: number;
  itemByTaskPath: Map<string, TimelineItem>;
  criticalTaskSet: Set<string>;
}

export interface TimelinePackOptions {
  groupByModule: boolean;
  hideUpToDate: boolean;
  showTransforms: boolean;
}

function packItemsGreedy(rawItems: TimelineItem[], startLane: number, bandLabel: string | null): TimelineLane[] {
  const sorted = [...rawItems].sort(
    (a, b) => a.startMs - b.startMs || b.durationMs - a.durationMs || a.taskPath.localeCompare(b.taskPath)
  );
  const laneEndMs: number[] = [];
  const laneItems: TimelineItem[][] = [];

  for (const item of sorted) {
    let targetLane = -1;
    for (let i = 0; i < laneEndMs.length; i++) {
      if (laneEndMs[i] <= item.startMs) {
        targetLane = i;
        break;
      }
    }
    if (targetLane === -1) {
      targetLane = laneEndMs.length;
      laneEndMs.push(item.endMs);
      laneItems.push([]);
    } else {
      laneEndMs[targetLane] = Math.max(laneEndMs[targetLane], item.endMs);
    }
    const packed: TimelineItem = { ...item, laneIndex: startLane + targetLane };
    laneItems[targetLane].push(packed);
  }

  return laneItems.map((items, idx) => ({
    laneIndex: startLane + idx,
    bandLabel: idx === 0 ? bandLabel : null,
    items
  }));
}

function shortTaskLabel(span: TaskExecutionSpan): string {
  const idx = span.taskPath.lastIndexOf(":");
  return idx >= 0 ? span.taskPath.slice(idx + 1) : span.taskPath;
}

export function packTimelineLanes(
  trace: ExecutionTrace,
  criticalPath: RuntimeCriticalPathReport | null | undefined,
  opts: TimelinePackOptions
): TimelineLayout {
  const originMs = trace.metadata.buildStartEpochMs;
  let maxEndMs = trace.metadata.wallClockMs;
  const visibleTasks: TimelineItem[] = [];

  for (let i = 0; i < trace.tasks.length; i++) {
    const s = trace.tasks[i];
    if (
      opts.hideUpToDate &&
      (s.outcome === TASK_OUTCOMES.UP_TO_DATE ||
        s.outcome === TASK_OUTCOMES.NO_SOURCE ||
        s.outcome === TASK_OUTCOMES.SKIPPED)
    ) {
      continue;
    }
    const startMs = Math.max(0, s.startEpochMs - originMs);
    const endMs = Math.max(startMs, s.endEpochMs - originMs);
    if (endMs > maxEndMs) maxEndMs = endMs;

    visibleTasks.push({
      id: `t:${i}:${s.taskPath}`,
      kind: "task",
      taskPath: s.taskPath,
      label: shortTaskLabel(s),
      modulePath: s.modulePath,
      startMs,
      endMs,
      durationMs: Math.max(0, s.durationMs),
      outcome: s.outcome,
      isIncremental: s.isIncremental,
      executionReasons: s.executionReasons,
      failureMessage: s.failureMessage,
      laneIndex: 0
    });
  }

  const lanes: TimelineLane[] = [];
  const bands: TimelineBand[] = [];

  if (opts.groupByModule) {
    const byModule = new Map<string, TimelineItem[]>();
    const modWeight = new Map<string, number>();
    for (const item of visibleTasks) {
      const list = byModule.get(item.modulePath);
      if (list) list.push(item);
      else byModule.set(item.modulePath, [item]);
      const add = item.outcome === TASK_OUTCOMES.EXECUTED || item.outcome === TASK_OUTCOMES.FAILED
        ? item.durationMs + 10_000
        : item.durationMs;
      modWeight.set(item.modulePath, (modWeight.get(item.modulePath) ?? 0) + add);
    }

    const sortedMods = Array.from(byModule.keys()).sort(
      (a, b) => (modWeight.get(b) ?? 0) - (modWeight.get(a) ?? 0) || a.localeCompare(b)
    );
    for (const mod of sortedMods) {
      const startLane = lanes.length;
      const packed = packItemsGreedy(byModule.get(mod) ?? [], startLane, mod);
      lanes.push(...packed);
      bands.push({ label: mod, startLane, laneCount: packed.length });
    }
  } else if (visibleTasks.length > 0) {
    const packed = packItemsGreedy(visibleTasks, 0, null);
    lanes.push(...packed);
  }

  if (opts.showTransforms && trace.transforms.length > 0) {
    const transformItems: TimelineItem[] = trace.transforms.map((tr, i) => {
      const startMs = Math.max(0, tr.startEpochMs - originMs);
      const endMs = Math.max(startMs, tr.endEpochMs - originMs);
      if (endMs > maxEndMs) maxEndMs = endMs;
      return {
        id: `tr:${i}`,
        kind: "transform",
        taskPath: `${tr.transformerName} (${tr.subjectName})`,
        label: tr.transformerName,
        modulePath: tr.subjectName,
        startMs,
        endMs,
        durationMs: Math.max(0, tr.durationMs),
        outcome: tr.succeeded ? "TRANSFORM" : TASK_OUTCOMES.FAILED,
        isIncremental: false,
        executionReasons: [],
        laneIndex: 0
      };
    });
    const startLane = lanes.length;
    const packed = packItemsGreedy(transformItems, startLane, "Transforms");
    lanes.push(...packed);
    bands.push({ label: "Transforms", startLane, laneCount: packed.length });
  }

  const itemByTaskPath = new Map<string, TimelineItem>();
  for (const lane of lanes) {
    for (const item of lane.items) {
      if (item.kind === "task") itemByTaskPath.set(item.taskPath, item);
    }
  }

  const criticalTaskSet = new Set<string>(
    criticalPath?.nodes.map((n) => n.taskPath) ?? []
  );

  return {
    totalDurationMs: Math.max(1, maxEndMs),
    lanes,
    bands,
    leftGutterWidth: opts.groupByModule ? 168 : 0,
    itemByTaskPath,
    criticalTaskSet
  };
}
