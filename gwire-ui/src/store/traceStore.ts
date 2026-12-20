import { create } from "zustand";
import {
  fetchTraceCacheDoctor,
  fetchTraceCriticalPath,
  fetchTraceDetail,
  fetchTraces
} from "@/api/client";
import type {
  CacheDoctorReport,
  ExecutionTrace,
  RuntimeCriticalPathReport,
  TraceListEntry
} from "@/types";
import { useRunsStore } from "./runsStore";

const activeTraceControllers = new Set<AbortController>();

export function cancelAllTraceQueries(): void {
  for (const controller of activeTraceControllers) {
    controller.abort();
  }
  activeTraceControllers.clear();
}

function trackController(): AbortController {
  const controller = new AbortController();
  activeTraceControllers.add(controller);
  return controller;
}

interface TraceState {
  tracesById: Record<string, ExecutionTrace>;
  cacheDoctorById: Record<string, CacheDoctorReport>;
  criticalPathById: Record<string, RuntimeCriticalPathReport>;
  listByRunId: Record<string, TraceListEntry[]>;
  loadingByKey: Record<string, boolean>;
  errorByKey: Record<string, string | null>;

  loadRunTraceList: (runId: string) => Promise<void>;
  loadTraceBundle: (runId: string, traceId: string) => Promise<void>;
}

export const useTraceStore = create<TraceState>((set, get) => ({
  tracesById: {},
  cacheDoctorById: {},
  criticalPathById: {},
  listByRunId: {},
  loadingByKey: {},
  errorByKey: {},

  loadRunTraceList: async (runId) => {
    if (!runId) return;
    const key = `list:${runId}`;
    const controller = trackController();
    set((state) => ({
      loadingByKey: { ...state.loadingByKey, [key]: true },
      errorByKey: { ...state.errorByKey, [key]: null }
    }));
    try {
      const payload = await fetchTraces(runId, controller.signal);
      if (controller.signal.aborted || useRunsStore.getState().activeRunId !== runId) {
        return;
      }
      set((state) => ({
        listByRunId: { ...state.listByRunId, [runId]: payload.traces },
        loadingByKey: { ...state.loadingByKey, [key]: false }
      }));
    } catch (err) {
      if (controller.signal.aborted || useRunsStore.getState().activeRunId !== runId) {
        return;
      }
      const message = err instanceof Error ? err.message : String(err);
      set((state) => ({
        loadingByKey: { ...state.loadingByKey, [key]: false },
        errorByKey: { ...state.errorByKey, [key]: message }
      }));
    } finally {
      activeTraceControllers.delete(controller);
    }
  },

  loadTraceBundle: async (runId, traceId) => {
    if (!runId || !traceId) return;
    const s = get();
    if (s.tracesById[traceId] && s.cacheDoctorById[traceId] && s.criticalPathById[traceId]) {
      return;
    }

    const key = `bundle:${traceId}`;
    const controller = trackController();
    set((state) => ({
      loadingByKey: { ...state.loadingByKey, [key]: true },
      errorByKey: { ...state.errorByKey, [key]: null }
    }));

    try {
      const [trace, criticalPath, cacheDoctor] = await Promise.all([
        fetchTraceDetail(traceId, controller.signal),
        fetchTraceCriticalPath(traceId, controller.signal),
        fetchTraceCacheDoctor(traceId, controller.signal)
      ]);
      if (controller.signal.aborted || useRunsStore.getState().activeRunId !== runId) {
        return;
      }
      set((state) => ({
        tracesById: { ...state.tracesById, [traceId]: trace },
        criticalPathById: { ...state.criticalPathById, [traceId]: criticalPath },
        cacheDoctorById: { ...state.cacheDoctorById, [traceId]: cacheDoctor },
        loadingByKey: { ...state.loadingByKey, [key]: false }
      }));
    } catch (err) {
      if (controller.signal.aborted || useRunsStore.getState().activeRunId !== runId) {
        return;
      }
      const message = err instanceof Error ? err.message : String(err);
      set((state) => ({
        loadingByKey: { ...state.loadingByKey, [key]: false },
        errorByKey: { ...state.errorByKey, [key]: message }
      }));
    } finally {
      activeTraceControllers.delete(controller);
    }
  }
}));
