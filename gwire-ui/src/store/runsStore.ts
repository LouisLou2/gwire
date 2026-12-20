import { create } from "zustand";
import {
  activateSnapshot,
  fetchHealth,
  fetchPrefs,
  fetchSnapshot,
  fetchSnapshots,
  fetchStatus,
  refreshSnapshot
} from "@/api/client";
import type { BuildRun } from "@/types";
import { usePrefsStore } from "./prefsStore";
import { abortInFlightQueries, buildRunRecord, type RunsState } from "./runs/runHelpers";
import { useTabsStore } from "./tabsStore";

export { PALETTE_MODES, type PaletteMode, type PalettePreset } from "./runs/runHelpers";

let highlightClearTimer: number | null = null;
let noticeSeq = 0;

export const useRunsStore = create<RunsState>((set, get) => ({
  runsById: {},
  runOrder: [],
  activeRunId: null,
  healthByRunId: {},
  status: null,
  loading: true,
  switchingRunId: null,
  refreshing: false,
  loadError: null,
  paletteOpen: false,
  palettePreset: null,
  highlightedRunId: null,
  notice: null,

  loadInitial: async () => {
    const controller = abortInFlightQueries();
    const signal = controller.signal;
    set({ loading: true, loadError: null });
    try {
      const [snapData, snapshotsData, healthData, prefData, statusData] = await Promise.all([
        fetchSnapshot(signal),
        fetchSnapshots(signal),
        fetchHealth(signal),
        fetchPrefs(signal),
        fetchStatus(signal).catch(() => null)
      ]);
      if (signal.aborted) return;
      usePrefsStore.getState().hydratePrefs(prefData);

      const nextRunsById: Record<string, BuildRun> = {};
      const nextOrder: string[] = [];
      for (const meta of snapshotsData.snapshots) {
        nextOrder.push(meta.id);
        nextRunsById[meta.id] = buildRunRecord(meta, undefined, snapData);
      }
      const activeId = snapData.snapshotHash;
      if (!nextRunsById[activeId]) {
        nextOrder.unshift(activeId);
        nextRunsById[activeId] = {
          runId: activeId,
          meta: {
            id: activeId,
            fileName: `${activeId}.json`,
            rootProject: snapData.snapshot.rootProject,
            requestedTasks: snapData.snapshot.requestedTasks,
            generatedAt: snapData.snapshot.generatedAt,
            gradleVersion: snapData.snapshot.collector?.gradleVersion,
            extractorVersion: snapData.snapshot.collector?.extractorVersion,
            hooksFired: snapData.snapshot.collector?.hooksFired,
            gitBranch: snapData.snapshot.collector?.gitBranch,
            gitShortSha: snapData.snapshot.collector?.gitShortSha,
            nodeCount: snapData.snapshot.nodes.length,
            edgeCount: snapData.snapshot.edges.length,
            isActive: true,
            capabilities: snapData.capabilities
          },
          snapshot: snapData,
          traces: snapData.traces ?? [],
          capabilities: snapData.capabilities
        };
      }

      useTabsStore.getState().ensureRunWorkspace(activeId);
      set({
        runsById: nextRunsById,
        runOrder: nextOrder,
        activeRunId: activeId,
        healthByRunId: { [activeId]: healthData },
        status: statusData,
        loading: false
      });
    } catch (err) {
      if (signal.aborted) return;
      set({ loadError: err instanceof Error ? err.message : String(err), loading: false });
    }
  },

  switchRun: async (targetRunId) => {
    const prevActive = get().activeRunId;
    if (prevActive === targetRunId && get().runsById[targetRunId]?.snapshot) {
      useTabsStore.getState().ensureRunWorkspace(targetRunId);
      return;
    }

    const controller = abortInFlightQueries();
    const signal = controller.signal;
    set({
      activeRunId: targetRunId,
      switchingRunId: targetRunId,
      loadError: null,
      highlightedRunId: null,
      notice: null
    });
    useTabsStore.getState().ensureRunWorkspace(targetRunId);

    try {
      const switchedPayload = await activateSnapshot(targetRunId, signal);
      if (signal.aborted || get().activeRunId !== targetRunId || switchedPayload.snapshotHash !== targetRunId) {
        return;
      }

      const [snapshotsData, healthData, statusData] = await Promise.all([
        fetchSnapshots(signal),
        fetchHealth(signal),
        fetchStatus(signal).catch(() => null)
      ]);
      if (signal.aborted || get().activeRunId !== targetRunId) return;

      const existingRuns = get().runsById;
      const nextRunsById: Record<string, BuildRun> = {};
      const nextOrder: string[] = [];
      for (const meta of snapshotsData.snapshots) {
        nextOrder.push(meta.id);
        nextRunsById[meta.id] = buildRunRecord(meta, existingRuns[meta.id], switchedPayload);
      }

      set((state) => ({
        runsById: nextRunsById,
        runOrder: nextOrder,
        healthByRunId: { ...state.healthByRunId, [targetRunId]: healthData },
        status: statusData,
        switchingRunId: null
      }));
    } catch (err) {
      if (signal.aborted || get().activeRunId !== targetRunId) return;
      set({
        activeRunId: prevActive,
        switchingRunId: null,
        loadError: err instanceof Error ? err.message : String(err)
      });
    }
  },

  pollStatus: async () => {
    const activeId = get().activeRunId;
    if (!activeId || get().switchingRunId) return;
    try {
      const nextStatus = await fetchStatus();
      if (get().activeRunId !== activeId || nextStatus.snapshotHash !== activeId) return;
      set({ status: nextStatus });
    } catch {
      // Ignore transient poll errors while keeping last known status
    }
  },

  refreshActiveRun: async () => {
    const expectedRunId = get().activeRunId;
    if (!expectedRunId) return;
    const controller = abortInFlightQueries();
    const signal = controller.signal;
    set({ refreshing: true, loadError: null });
    try {
      const nextPayload = await refreshSnapshot(signal);
      if (signal.aborted || get().activeRunId !== expectedRunId) return;

      const [snapshotsData, nextHealth, nextStatus] = await Promise.all([
        fetchSnapshots(signal),
        fetchHealth(signal),
        fetchStatus(signal).catch(() => null)
      ]);
      if (signal.aborted || get().activeRunId !== expectedRunId) return;

      const nextId = nextPayload.snapshotHash;
      const existingRuns = get().runsById;
      const nextRunsById: Record<string, BuildRun> = {};
      const nextOrder: string[] = [];
      for (const meta of snapshotsData.snapshots) {
        nextOrder.push(meta.id);
        nextRunsById[meta.id] = buildRunRecord(meta, existingRuns[meta.id], nextPayload);
      }
      useTabsStore.getState().ensureRunWorkspace(nextId);
      set((state) => ({
        runsById: nextRunsById,
        runOrder: nextOrder,
        activeRunId: nextId,
        healthByRunId: { ...state.healthByRunId, [nextId]: nextHealth },
        status: nextStatus,
        refreshing: false
      }));
    } catch (err) {
      if (signal.aborted) return;
      set({ loadError: err instanceof Error ? err.message : String(err), refreshing: false });
    }
  },

  reloadHealth: async (runId, opts, signal) => {
    try {
      const nextHealth = await fetchHealth(opts, signal);
      if (signal?.aborted || get().activeRunId !== runId) return;
      set((state) => ({
        healthByRunId: { ...state.healthByRunId, [runId]: nextHealth }
      }));
    } catch {
      // Aborted or failed health refresh leaves previous snapshot health intact
    }
  },

  setPaletteOpen: (open) => set(open ? { paletteOpen: true } : { paletteOpen: false, palettePreset: null }),

  openPaletteWithPreset: (preset) => set({ paletteOpen: true, palettePreset: preset }),

  notifyCrossRun: (targetRunId, message) => {
    if (highlightClearTimer !== null) window.clearTimeout(highlightClearTimer);
    noticeSeq += 1;
    const seq = noticeSeq;
    set({ highlightedRunId: targetRunId, notice: { id: seq, targetRunId, message } });
    highlightClearTimer = window.setTimeout(() => {
      if (get().notice?.id === seq) {
        set({ highlightedRunId: null, notice: null });
      }
    }, 4000);
  },

  dismissNotice: () => set({ highlightedRunId: null, notice: null })
}));
