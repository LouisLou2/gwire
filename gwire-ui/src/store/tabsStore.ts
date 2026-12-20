import { create } from "zustand";
import { tabKeyModules } from "@/lib/entityIds";
import {
  createInitialRunTabsState,
  updateRunWorkspace
} from "./tabs/tabHelpers";
import { usePrefsStore } from "./prefsStore";
import { createTabNavigationActions } from "./tabs/tabNavigationActions";
import { createTabQueryActions } from "./tabs/tabQueryActions";
import type { TabsState } from "./tabs/tabTypes";

export { cancelAllTabQueries } from "./tabs/tabHelpers";
export {
  type ContextMenuTarget,
  type DocumentTabInstance,
  type RunTabsState,
  type TabFilters,
  type ViewportSnapshot
} from "./tabs/tabTypes";

export const useTabsStore = create<TabsState>((set, get) => ({
  byRunId: {},
  contextMenu: null,

  openContextMenu: (menu) => set({ contextMenu: menu }),
  closeContextMenu: () => set({ contextMenu: null }),

  ensureRunWorkspace: (runId) => {
    if (get().byRunId[runId]) return;
    set((state) => ({
      byRunId: {
        ...state.byRunId,
        [runId]: createInitialRunTabsState(runId)
      }
    }));
  },

  activateTab: (runId, tabId) =>
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        if (!ws.tabs[tabId] || ws.activeTabId === tabId) return ws;
        return { ...ws, activeTabId: tabId };
      })
    ),

  pinTab: (runId, tabId) =>
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        const target = ws.tabs[tabId];
        if (!target || target.pinned) return ws;
        return {
          ...ws,
          tabs: { ...ws.tabs, [tabId]: { ...target, pinned: true } },
          previewTabId: ws.previewTabId === tabId ? null : ws.previewTabId
        };
      })
    ),

  closeTab: (runId, tabId) =>
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        const target = ws.tabs[tabId];
        if (!target || !target.closable) return ws;
        const nextTabs = { ...ws.tabs };
        delete nextTabs[tabId];
        const closedIdx = ws.tabOrder.indexOf(tabId);
        const nextOrder = ws.tabOrder.filter((id) => id !== tabId);
        const nextActive =
          ws.activeTabId === tabId
            ? nextOrder[Math.max(0, Math.min(closedIdx, nextOrder.length - 1))] ?? tabKeyModules()
            : ws.activeTabId;
        return {
          ...ws,
          tabs: nextTabs,
          tabOrder: nextOrder,
          activeTabId: nextActive,
          previewTabId: ws.previewTabId === tabId ? null : ws.previewTabId
        };
      })
    ),

  updateTabFilters: (runId, tabId, patch) =>
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        const target = ws.tabs[tabId];
        if (!target) return ws;
        return {
          ...ws,
          tabs: {
            ...ws.tabs,
            [tabId]: { ...target, pinned: true, filters: { ...target.filters, ...patch } }
          },
          previewTabId: ws.previewTabId === tabId ? null : ws.previewTabId
        };
      })
    ),

  toggleNamespaceCollapsed: (runId, tabId, ns) =>
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        const target = ws.tabs[tabId];
        if (!target) return ws;
        const prev = target.filters.collapsedNamespaces;
        const nextCollapsed = prev.includes(ns)
          ? prev.filter((item) => item !== ns)
          : [...prev, ns];
        return {
          ...ws,
          tabs: {
            ...ws.tabs,
            [tabId]: {
              ...target,
              pinned: true,
              filters: { ...target.filters, collapsedNamespaces: nextCollapsed }
            }
          },
          previewTabId: ws.previewTabId === tabId ? null : ws.previewTabId
        };
      })
    ),

  setAllNamespacesCollapsed: (runId, tabId, namespaces) =>
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        const target = ws.tabs[tabId];
        if (!target) return ws;
        return {
          ...ws,
          tabs: {
            ...ws.tabs,
            [tabId]: {
              ...target,
              pinned: true,
              filters: { ...target.filters, collapsedNamespaces: namespaces }
            }
          },
          previewTabId: ws.previewTabId === tabId ? null : ws.previewTabId
        };
      })
    ),

  triggerRelayout: (runId, tabId) =>
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        const target = ws.tabs[tabId];
        if (!target) return ws;
        return {
          ...ws,
          tabs: { ...ws.tabs, [tabId]: { ...target, relayoutNonce: target.relayoutNonce + 1 } }
        };
      })
    ),

  saveTabViewport: (runId, tabId, viewport) =>
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        const target = ws.tabs[tabId];
        if (!target) return ws;
        return { ...ws, tabs: { ...ws.tabs, [tabId]: { ...target, viewport } } };
      })
    ),

  setTabSelection: (runId, tabId, ref, dimCanvas) => {
    if (ref && usePrefsStore.getState().prefs.sidebarCollapsed) {
      usePrefsStore.getState().updatePrefs({ sidebarCollapsed: false });
    }
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        const target = ws.tabs[tabId];
        if (!target) return ws;
        return {
          ...ws,
          tabs: { ...ws.tabs, [tabId]: { ...target, selectedRef: ref, canvasDimmed: dimCanvas } }
        };
      })
    );
  },

  clearTabDimming: (runId, tabId) =>
    set((state) =>
      updateRunWorkspace(state, runId, (ws) => {
        const target = ws.tabs[tabId];
        if (!target || !target.canvasDimmed) return ws;
        return {
          ...ws,
          tabs: { ...ws.tabs, [tabId]: { ...target, canvasDimmed: false } }
        };
      })
    ),

  ...createTabQueryActions(set, get),
  ...createTabNavigationActions(set, get)
}));
