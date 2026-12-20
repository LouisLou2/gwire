import { fetchBlastRadius, fetchDiff, fetchPath } from "@/api/client";
import { buildHighlightOverlayFromBlast } from "@/features/graph/builders/blastGraphBuilder";
import { buildHighlightOverlayFromPath } from "@/features/graph/builders/whyPathGraphBuilder";
import { tabKeyBlastRadius, tabKeyDiff, tabKeyWhyPath } from "@/lib/entityIds";
import { BLAST_GRANULARITIES, DOCUMENT_TAB_KINDS, type BlastGranularity } from "@/types";
import { useRunsStore } from "../runsStore";
import { useSurfaceStore } from "../surfaceStore";
import { insertDocumentTab, makeBaseTab, runTabAsyncQuery, updateRunWorkspace } from "./tabHelpers";
import type { TabsGet, TabsSet, TabsState } from "./tabTypes";

type QueryActionKeys =
  | "openDiffTab"
  | "setDiffDrillModule"
  | "openWhyPathTab"
  | "openBlastRadiusTab"
  | "applyTabHighlightOverlay"
  | "highlightInCurrentView";

export function createTabQueryActions(set: TabsSet, get: TabsGet): Pick<TabsState, QueryActionKeys> {
  return {
    openDiffTab: async (runId, baselineRunId, opts) => {
      useSurfaceStore.getState().setSurface("architecture");
      const targetId = tabKeyDiff(baselineRunId, runId);
      const shouldPin = opts?.pinned ?? true;
      const shortSha = useRunsStore.getState().runsById[baselineRunId]?.meta?.gitShortSha;
      const shortBase = shortSha ? `@${shortSha}` : baselineRunId.slice(0, 8);

      set((state) =>
        updateRunWorkspace(state, runId, (ws) => {
          const existing = ws.tabs[targetId];
          if (existing) {
            return {
              ...ws,
              activeTabId: targetId,
              tabs: {
                ...ws.tabs,
                [targetId]: {
                  ...existing,
                  pinned: existing.pinned || shouldPin,
                  diffDrillModule:
                    opts?.drillModule !== undefined ? opts.drillModule : existing.diffDrillModule
                }
              }
            };
          }
          const tab = makeBaseTab(targetId, runId, DOCUMENT_TAB_KINDS.DIFF, `Diff ${shortBase}`, shouldPin, {
            diffBaselineRunId: baselineRunId,
            diffDrillModule: opts?.drillModule ?? null,
            diffData: null,
            queryLoading: true,
            queryError: null
          });
          return insertDocumentTab(ws, tab, shouldPin);
        })
      );

      if (get().byRunId[runId]?.tabs[targetId]?.diffData) return targetId;
      await runTabAsyncQuery(
        runId,
        targetId,
        (signal) => fetchDiff(baselineRunId, signal),
        (curr, diffData) => ({ ...curr, diffData, queryLoading: false, queryError: null }),
        set
      );
      return targetId;
    },

    setDiffDrillModule: (runId, tabId, modulePath) =>
      set((state) =>
        updateRunWorkspace(state, runId, (ws) => {
          const curr = ws.tabs[tabId];
          if (!curr || curr.diffDrillModule === modulePath) return ws;
          return {
            ...ws,
            tabs: {
              ...ws.tabs,
              [tabId]: {
                ...curr,
                pinned: true,
                diffDrillModule: modulePath,
                selectedRef: null,
                canvasDimmed: false
              }
            },
            previewTabId: ws.previewTabId === tabId ? null : ws.previewTabId
          };
        })
      ),

    openWhyPathTab: async (runId, from, to, all = false, opts) => {
      useSurfaceStore.getState().setSurface("architecture");
      const cleanFrom = from?.trim() || "";
      const targetId = tabKeyWhyPath(cleanFrom, to);
      const shouldPin = opts?.pinned ?? false;
      const title = cleanFrom ? `${cleanFrom} -> ${to}` : `Why ${to}`;

      set((state) =>
        updateRunWorkspace(state, runId, (ws) => {
          const existing = ws.tabs[targetId];
          if (existing) {
            return {
              ...ws,
              activeTabId: targetId,
              previewTabId: ws.previewTabId === targetId && shouldPin ? null : ws.previewTabId,
              tabs: {
                ...ws.tabs,
                [targetId]: {
                  ...existing,
                  pinned: existing.pinned || shouldPin,
                  queryLoading: existing.pathAll !== all || !existing.pathData,
                  queryError: null
                }
              }
            };
          }
          const tab = makeBaseTab(targetId, runId, DOCUMENT_TAB_KINDS.WHY_PATH, title, shouldPin, {
            pathFrom: cleanFrom || null,
            pathTo: to,
            pathAll: all,
            pathData: null,
            queryLoading: true,
            queryError: null
          });
          return insertDocumentTab(ws, tab, shouldPin);
        })
      );

      await runTabAsyncQuery(
        runId,
        targetId,
        (signal) => fetchPath(cleanFrom || null, to, all, signal),
        (curr, pathData) => ({ ...curr, pathAll: all, pathData, queryLoading: false, queryError: null }),
        set
      );
      return targetId;
    },

    openBlastRadiusTab: async (runId, target, granularity, opts) => {
      useSurfaceStore.getState().setSurface("architecture");
      const resolvedGranularity: BlastGranularity =
        granularity ??
        (target.startsWith(":") && target.indexOf(":", 1) === -1
          ? BLAST_GRANULARITIES.MODULE
          : useRunsStore
                .getState()
                .runsById[runId]?.snapshot?.modules.modules.some((m) => m.module === target)
            ? BLAST_GRANULARITIES.MODULE
            : BLAST_GRANULARITIES.TASK);
      const targetId = tabKeyBlastRadius(target, resolvedGranularity);
      const shouldPin = opts?.pinned ?? false;

      set((state) =>
        updateRunWorkspace(state, runId, (ws) => {
          const existing = ws.tabs[targetId];
          if (existing) {
            return {
              ...ws,
              activeTabId: targetId,
              previewTabId: ws.previewTabId === targetId && shouldPin ? null : ws.previewTabId,
              tabs: {
                ...ws.tabs,
                [targetId]: {
                  ...existing,
                  pinned: existing.pinned || shouldPin,
                  queryLoading: !existing.blastData,
                  queryError: null
                }
              }
            };
          }
          const tab = makeBaseTab(targetId, runId, DOCUMENT_TAB_KINDS.BLAST_RADIUS, `Blast ${target}`, shouldPin, {
            blastTarget: target,
            blastGranularity: resolvedGranularity,
            blastData: null,
            queryLoading: true,
            queryError: null
          });
          return insertDocumentTab(ws, tab, shouldPin);
        })
      );

      if (get().byRunId[runId]?.tabs[targetId]?.blastData) return targetId;

      await runTabAsyncQuery(
        runId,
        targetId,
        (signal) => fetchBlastRadius(target, resolvedGranularity, signal),
        (curr, blastData) => ({ ...curr, blastData, queryLoading: false, queryError: null }),
        set
      );
      return targetId;
    },

    applyTabHighlightOverlay: (runId, tabId, overlay) =>
      set((state) =>
        updateRunWorkspace(state, runId, (ws) => {
          const curr = ws.tabs[tabId];
          if (!curr) return ws;
          return { ...ws, tabs: { ...ws.tabs, [tabId]: { ...curr, highlightOverlay: overlay } } };
        })
      ),

    highlightInCurrentView: async (runId, tabId, mode, target, from) => {
      const payload = useRunsStore.getState().runsById[runId]?.snapshot;
      if (!payload) return;
      await runTabAsyncQuery(
        runId,
        `${tabId}:overlay`,
        (signal) =>
          mode === "blast"
            ? fetchBlastRadius(target, undefined, signal).then((res) =>
                buildHighlightOverlayFromBlast(payload, res)
              )
            : fetchPath(from ?? null, target, false, signal).then((res) =>
                buildHighlightOverlayFromPath(payload, res)
              ),
        (curr, overlay) => ({ ...curr, highlightOverlay: overlay }),
        set
      );
    }
  };
}
