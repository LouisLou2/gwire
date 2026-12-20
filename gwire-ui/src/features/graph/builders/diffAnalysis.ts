import { DIFF_STATUSES, type DiffStatus, type GraphDiff, type GraphEdge, type UiSnapshotPayload } from "@/types";
import { CY_CLASSES } from "../theme/cyClasses";

export interface ModuleDiffDelta {
  module: string;
  status: DiffStatus | "modified";
  addedTasks: number;
  removedTasks: number;
}

export interface DiffAnalysisSummary {
  moduleDeltas: ModuleDiffDelta[];
  addedModuleCount: number;
  removedModuleCount: number;
  modifiedModuleCount: number;
  cascadingEntryEdges: GraphEdge[];
  deltaByModule: Map<string, ModuleDiffDelta>;
}

export const DIFF_CLASS_BY_STATUS: Record<DiffStatus | "modified", string> = {
  added: CY_CLASSES.DIFF_ADDED,
  removed: CY_CLASSES.DIFF_REMOVED,
  modified: CY_CLASSES.DIFF_MODIFIED,
  unchanged: CY_CLASSES.DIFF_UNCHANGED
};

export function analyzeGraphDiff(
  payload: UiSnapshotPayload,
  diff: GraphDiff
): DiffAnalysisSummary {
  const currentModules = new Set(payload.modules.modules.map((m) => m.module));
  const addedTasksByMod = new Map<string, number>();
  const removedTasksByMod = new Map<string, number>();
  const addedTaskSet = new Set(diff.addedNodes.map((n) => n.path));
  const removedTaskSet = new Set(diff.removedNodes.map((n) => n.path));

  for (const n of diff.addedNodes) {
    addedTasksByMod.set(n.module, (addedTasksByMod.get(n.module) ?? 0) + 1);
  }
  for (const n of diff.removedNodes) {
    removedTasksByMod.set(n.module, (removedTasksByMod.get(n.module) ?? 0) + 1);
  }

  const allModules = new Set<string>([
    ...currentModules,
    ...addedTasksByMod.keys(),
    ...removedTasksByMod.keys()
  ]);
  for (const me of [...diff.addedModuleEdges, ...diff.removedModuleEdges]) {
    allModules.add(me.fromModule);
    allModules.add(me.toModule);
  }

  const currentCountsByMod = new Map<string, number>(
    payload.modules.modules.map((m) => [m.module, m.taskCount])
  );

  const moduleDeltas: ModuleDiffDelta[] = [];
  const deltaByModule = new Map<string, ModuleDiffDelta>();
  let addedModuleCount = 0;
  let removedModuleCount = 0;
  let modifiedModuleCount = 0;

  for (const mod of Array.from(allModules).sort()) {
    const addedTasks = addedTasksByMod.get(mod) ?? 0;
    const removedTasks = removedTasksByMod.get(mod) ?? 0;
    const currTotal = currentCountsByMod.get(mod) ?? 0;
    const inCurr = currentModules.has(mod);
    let status: DiffStatus | "modified";

    if (!inCurr && removedTasks > 0) {
      status = DIFF_STATUSES.REMOVED;
      removedModuleCount += 1;
    } else if (inCurr && addedTasks > 0 && currTotal > 0 && addedTasks >= currTotal) {
      status = DIFF_STATUSES.ADDED;
      addedModuleCount += 1;
    } else if (addedTasks > 0 || removedTasks > 0) {
      status = "modified";
      modifiedModuleCount += 1;
    } else {
      status = DIFF_STATUSES.UNCHANGED;
    }

    const entry: ModuleDiffDelta = { module: mod, status, addedTasks, removedTasks };
    moduleDeltas.push(entry);
    deltaByModule.set(mod, entry);
  }

  const cascadingEntryEdges: GraphEdge[] = [
    ...diff.addedEdges.filter((e) => addedTaskSet.has(e.to) && !addedTaskSet.has(e.from)),
    ...diff.removedEdges.filter((e) => removedTaskSet.has(e.to) && !removedTaskSet.has(e.from))
  ];

  return {
    moduleDeltas,
    addedModuleCount,
    removedModuleCount,
    modifiedModuleCount,
    cascadingEntryEdges,
    deltaByModule
  };
}
