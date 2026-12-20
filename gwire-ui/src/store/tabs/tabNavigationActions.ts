import {
  moduleOfTaskPath,
  tabKeyDiff,
  tabKeyModules,
  tabKeyModuleTasks
} from "@/lib/entityIds";
import { DOCUMENT_TAB_KINDS } from "@/types";
import { useRunsStore } from "../runsStore";
import { useSurfaceStore } from "../surfaceStore";
import {
  createInitialRunTabsState,
  defaultTabFilters,
  insertDocumentTab,
  updateRunWorkspace
} from "./tabHelpers";
import type { TabsGet, TabsSet, TabsState } from "./tabTypes";

type NavActionKeys =
  | "openModuleTasksTab"
  | "inspect"
  | "locate";

let locateSeq = 0;

export function createTabNavigationActions(
  set: TabsSet,
  get: TabsGet
): Pick<TabsState, NavActionKeys> {
  return {
    openModuleTasksTab: (runId, modulePath, opts) => {
      useSurfaceStore.getState().setSurface("architecture");
      const targetId = tabKeyModuleTasks(modulePath);
      const shouldPin = opts?.pinned ?? false;
      set((state) =>
        updateRunWorkspace(state, runId, (ws) => {
          const existing = ws.tabs[targetId];
          if (existing) {
            const updated = {
              ...existing,
              pinned: existing.pinned || shouldPin,
              selectedRef: opts?.selection !== undefined ? opts.selection : existing.selectedRef,
              canvasDimmed:
                opts?.dimCanvas !== undefined ? opts.dimCanvas : existing.canvasDimmed
            };
            return {
              ...ws,
              tabs: { ...ws.tabs, [targetId]: updated },
              activeTabId: targetId,
              previewTabId:
                ws.previewTabId === targetId && updated.pinned ? null : ws.previewTabId
            };
          }
          return insertDocumentTab(
            ws,
            {
              id: targetId,
              runId,
              kind: DOCUMENT_TAB_KINDS.MODULE_TASKS,
              title: modulePath === ":" ? "(root)" : modulePath,
              pinned: shouldPin,
              closable: true,
              modulePath,
              viewport: null,
              selectedRef: opts?.selection ?? null,
              canvasDimmed: opts?.dimCanvas ?? false,
              filters: defaultTabFilters(),
              relayoutNonce: 0
            },
            shouldPin
          );
        })
      );
      return targetId;
    },

    inspect: (ref) => {
      const activeRunId = useRunsStore.getState().activeRunId;
      if (!activeRunId) return;
      if (ref.runId !== activeRunId) {
        useRunsStore
          .getState()
          .notifyCrossRun(
            ref.runId,
            `Target belongs to another snapshot (${ref.runId.slice(0, 8)}). Switch run in Left Rail.`
          );
        return;
      }
      const ws = get().byRunId[activeRunId];
      if (!ws) return;
      get().setTabSelection(activeRunId, ws.activeTabId, ref, false);
    },

    locate: (ref) => {
      const activeRunId = useRunsStore.getState().activeRunId;
      if (!activeRunId) return;
      if (ref.runId !== activeRunId) {
        useRunsStore
          .getState()
          .notifyCrossRun(
            ref.runId,
            `Target belongs to another snapshot (${ref.runId.slice(0, 8)}). Click to switch run.`
          );
        return;
      }

      const ws = get().byRunId[activeRunId] ?? createInitialRunTabsState(activeRunId);
      const activeTab = ws.tabs[ws.activeTabId];

      let targetTabId: string;
      if (ref.kind === "diff-module" || ref.kind === "diff-task") {
        targetTabId = tabKeyDiff(ref.baselineRunId, activeRunId);
      } else if (
        activeTab?.kind === DOCUMENT_TAB_KINDS.WHY_PATH ||
        activeTab?.kind === DOCUMENT_TAB_KINDS.BLAST_RADIUS
      ) {
        targetTabId = activeTab.id;
      } else if (ref.kind === "module" || ref.kind === "module-edge") {
        targetTabId = tabKeyModules();
      } else if (ref.kind === "task" || ref.kind === "stub") {
        const owningModule = ref.kind === "stub" ? ref.focusModule : ref.module;
        if (
          activeTab?.kind === DOCUMENT_TAB_KINDS.MODULE_TASKS &&
          (activeTab.modulePath === owningModule || activeTab.filters.externalNodeMode !== "internal")
        ) {
          targetTabId = activeTab.id;
        } else {
          targetTabId = get().openModuleTasksTab(activeRunId, owningModule, {
            selection: ref,
            dimCanvas: true
          });
        }
      } else if (ref.kind === "task-edge") {
        targetTabId =
          activeTab?.kind === DOCUMENT_TAB_KINDS.MODULE_TASKS
            ? activeTab.id
            : get().openModuleTasksTab(activeRunId, moduleOfTaskPath(ref.from), {
                selection: ref,
                dimCanvas: true
              });
      } else {
        targetTabId = ws.activeTabId;
      }

      locateSeq += 1;
      const seq = locateSeq;
      useSurfaceStore.getState().setSurface("architecture");
      set((state) =>
        updateRunWorkspace(state, activeRunId, (curr) => {
          const target = curr.tabs[targetTabId];
          if (!target) return curr;
          return {
            ...curr,
            activeTabId: targetTabId,
            tabs: {
              ...curr.tabs,
              [targetTabId]: { ...target, selectedRef: ref, canvasDimmed: true }
            },
            locateRequest: { tabId: targetTabId, ref, nonce: seq }
          };
        })
      );
    }
  };
}
