import { tabKeyModules } from "@/lib/entityIds";
import { DOCUMENT_TAB_KINDS } from "@/types";
import { usePrefsStore } from "../prefsStore";
import { useRunsStore } from "../runsStore";
import {
  type DocumentTabInstance,
  type RunTabsState,
  type TabFilters,
  type TabsSet,
  type TabsState
} from "./tabTypes";

const tabQueryControllers = new Map<string, AbortController>();

export function cancelAllTabQueries(): void {
  for (const controller of tabQueryControllers.values()) {
    controller.abort();
  }
  tabQueryControllers.clear();
}

export function abortTabQuery(key: string): AbortController {
  tabQueryControllers.get(key)?.abort();
  const next = new AbortController();
  tabQueryControllers.set(key, next);
  return next;
}

export async function runTabAsyncQuery<T>(
  runId: string,
  tabId: string,
  fetcher: (signal: AbortSignal) => Promise<T>,
  applySuccess: (curr: DocumentTabInstance, data: T) => DocumentTabInstance,
  set: TabsSet
): Promise<void> {
  const controller = abortTabQuery(`${runId}:${tabId}`);
  try {
    const data = await fetcher(controller.signal);
    if (controller.signal.aborted || useRunsStore.getState().activeRunId !== runId) {
      return;
    }
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        const curr = ws.tabs[tabId];
        if (!curr) return ws;
        return {
          ...ws,
          tabs: { ...ws.tabs, [tabId]: applySuccess(curr, data) }
        };
      })
    );
  } catch (err) {
    if (controller.signal.aborted || useRunsStore.getState().activeRunId !== runId) {
      return;
    }
    const message = err instanceof Error ? err.message : String(err);
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        const curr = ws.tabs[tabId];
        if (!curr) return ws;
        return {
          ...ws,
          tabs: {
            ...ws.tabs,
            [tabId]: { ...curr, queryLoading: false, queryError: message }
          }
        };
      })
    );
  }
}

export function defaultTabFilters(): TabFilters {
  const prefs = usePrefsStore.getState().prefs;
  return {
    hideTransitiveEdges: prefs.hideTransitiveEdges,
    externalNodeMode: prefs.externalNodeMode,
    showLifecycleAnchors: false,
    layoutDirection: prefs.layoutDirection,
    collapsedNamespaces: [],
    autoungrabifyLock: false,
    hideUnchanged: true,
    includeAllScopes: false,
    includeLayerObservations: false,
    showLifecycleAnchorHubs: false
  };
}

export function makeBaseTab(
  id: string,
  runId: string,
  kind: DocumentTabInstance["kind"],
  title: string,
  pinned: boolean,
  extra?: Partial<DocumentTabInstance>
): DocumentTabInstance {
  return {
    id,
    runId,
    kind,
    title,
    pinned,
    closable: true,
    viewport: null,
    selectedRef: null,
    canvasDimmed: false,
    filters: defaultTabFilters(),
    relayoutNonce: 0,
    ...extra
  };
}

export function createInitialRunTabsState(runId: string): RunTabsState {
  const modulesTabId = tabKeyModules();
  return {
    tabs: {
      [modulesTabId]: {
        id: modulesTabId,
        runId,
        kind: DOCUMENT_TAB_KINDS.MODULES,
        title: "Modules",
        pinned: true,
        closable: false,
        viewport: null,
        selectedRef: null,
        canvasDimmed: false,
        filters: defaultTabFilters(),
        relayoutNonce: 0
      }
    },
    tabOrder: [modulesTabId],
    activeTabId: modulesTabId,
    previewTabId: null,
    locateRequest: null
  };
}

export function insertDocumentTab(
  ws: RunTabsState,
  newTab: DocumentTabInstance,
  shouldPin: boolean
): RunTabsState {
  const nextTabs = { ...ws.tabs };
  const nextOrder = [...ws.tabOrder];
  let nextPreviewId = ws.previewTabId;

  if (!shouldPin && nextPreviewId && nextTabs[nextPreviewId]) {
    delete nextTabs[nextPreviewId];
    const previewIdx = nextOrder.indexOf(nextPreviewId);
    if (previewIdx >= 0) nextOrder.splice(previewIdx, 1, newTab.id);
    else nextOrder.push(newTab.id);
  } else {
    nextOrder.push(newTab.id);
  }

  nextTabs[newTab.id] = { ...newTab, pinned: shouldPin };
  if (!shouldPin) {
    nextPreviewId = newTab.id;
  }

  return {
    ...ws,
    tabs: nextTabs,
    tabOrder: nextOrder,
    activeTabId: newTab.id,
    previewTabId: nextPreviewId
  };
}

export function updateRunWorkspace(
  state: TabsState,
  runId: string,
  updater: (ws: RunTabsState) => RunTabsState
): TabsState {
  const current = state.byRunId[runId] ?? createInitialRunTabsState(runId);
  const next = updater(current);
  if (next === current && state.byRunId[runId]) return state;
  return {
    ...state,
    byRunId: { ...state.byRunId, [runId]: next }
  };
}
