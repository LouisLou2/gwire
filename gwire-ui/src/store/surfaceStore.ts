import { create } from "zustand";
import {
  LIVE_RUN_VIEWS,
  WORKSPACE_SURFACES,
  type LiveRunView,
  type WorkspaceSurface
} from "@/types";

export type DiagnosticsCategoryId =
  | "cycles"
  | "api-exposure"
  | "blast-footprint"
  | "plugins"
  | "explicit-wiring"
  | "coupling-hubs";

interface SurfaceState {
  activeSurface: WorkspaceSurface;
  liveRunView: LiveRunView;
  diagnosticsCategory: DiagnosticsCategoryId;
  selectedTraceIdByRunId: Record<string, string | null>;
  timelineFocusRequest: { taskPath: string; nonce: number } | null;
  setSurface: (surface: WorkspaceSurface) => void;
  setLiveRunView: (view: LiveRunView) => void;
  setDiagnosticsCategory: (category: DiagnosticsCategoryId) => void;
  setSelectedTraceId: (runId: string, traceId: string | null) => void;
  openLiveRunView: (
    runId: string,
    view: LiveRunView,
    opts?: { traceId?: string | null; focusTaskPath?: string | null }
  ) => void;
}

let focusSeq = 0;

export const useSurfaceStore = create<SurfaceState>((set) => ({
  activeSurface: WORKSPACE_SURFACES.ARCHITECTURE,
  liveRunView: LIVE_RUN_VIEWS.TIMELINE,
  diagnosticsCategory: "cycles",
  selectedTraceIdByRunId: {},
  timelineFocusRequest: null,

  setSurface: (surface) => set({ activeSurface: surface }),

  setLiveRunView: (view) => set({ liveRunView: view }),

  setDiagnosticsCategory: (category) => set({ diagnosticsCategory: category }),

  setSelectedTraceId: (runId, traceId) =>
    set((state) => ({
      selectedTraceIdByRunId: {
        ...state.selectedTraceIdByRunId,
        [runId]: traceId
      }
    })),

  openLiveRunView: (runId, view, opts) =>
    set((state) => {
      const nextTraceId =
        opts?.traceId !== undefined
          ? opts.traceId
          : state.selectedTraceIdByRunId[runId] ?? null;
      const focusTaskPath = opts?.focusTaskPath ?? null;
      const nextFocus = focusTaskPath ? { taskPath: focusTaskPath, nonce: ++focusSeq } : state.timelineFocusRequest;
      return {
        activeSurface: WORKSPACE_SURFACES.LIVE_RUN,
        liveRunView: view,
        selectedTraceIdByRunId: {
          ...state.selectedTraceIdByRunId,
          [runId]: nextTraceId
        },
        timelineFocusRequest: nextFocus
      };
    })
}));
