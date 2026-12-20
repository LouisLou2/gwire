import { cancelAllTabQueries } from "@/store/tabsStore";
import { cancelAllTraceQueries } from "@/store/traceStore";
import type {
  BuildRun,
  CachedSnapshotMeta,
  HealthReport,
  UiSnapshotPayload,
  UiStatusPayload
} from "@/types";

let activeRunController: AbortController | null = null;

export function abortInFlightQueries(): AbortController {
  cancelAllTabQueries();
  cancelAllTraceQueries();
  if (activeRunController) {
    activeRunController.abort();
  }
  activeRunController = new AbortController();
  return activeRunController;
}

export function buildRunRecord(
  meta: CachedSnapshotMeta,
  existing: BuildRun | undefined,
  activePayload?: UiSnapshotPayload
): BuildRun {
  const isMatchedPayload = activePayload && activePayload.snapshotHash === meta.id;
  return {
    runId: meta.id,
    meta,
    snapshot: isMatchedPayload ? activePayload : existing?.snapshot ?? null,
    traces: isMatchedPayload
      ? (activePayload.traces ?? [])
      : (meta.traces ?? existing?.traces ?? []),
    capabilities: isMatchedPayload ? activePayload.capabilities : meta.capabilities
  };
}

export const PALETTE_MODES = ["jump", "path", "blast", "diff"] as const;
export type PaletteMode = (typeof PALETTE_MODES)[number];

export interface PalettePreset {
  mode: PaletteMode;
  from?: string;
  to?: string;
  target?: string;
}

export interface RunsState {
  runsById: Record<string, BuildRun>;
  runOrder: string[];
  activeRunId: string | null;
  healthByRunId: Record<string, HealthReport>;
  status: UiStatusPayload | null;
  loading: boolean;
  switchingRunId: string | null;
  refreshing: boolean;
  loadError: string | null;
  paletteOpen: boolean;
  palettePreset: PalettePreset | null;
  highlightedRunId: string | null;
  notice: { id: number; targetRunId?: string; message: string } | null;

  loadInitial: () => Promise<void>;
  switchRun: (targetRunId: string) => Promise<void>;
  pollStatus: () => Promise<void>;
  refreshActiveRun: () => Promise<void>;
  reloadHealth: (
    runId: string,
    opts: { includeAllScopes: boolean; includeLayerObservations: boolean },
    signal?: AbortSignal
  ) => Promise<void>;
  setPaletteOpen: (open: boolean) => void;
  openPaletteWithPreset: (preset: PalettePreset) => void;
  notifyCrossRun: (targetRunId: string, message: string) => void;
  dismissNotice: () => void;
}
