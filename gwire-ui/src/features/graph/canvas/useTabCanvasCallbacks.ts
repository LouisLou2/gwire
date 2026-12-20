import { useCallback } from "react";
import { useTabsStore, type ViewportSnapshot } from "@/store/tabsStore";
import { DOCUMENT_TAB_KINDS, type DocumentTabKind, type EntityRef } from "@/types";

export function useTabCanvasCallbacks(
  activeRunId: string | null,
  activeTabId: string | undefined,
  activeTabKind: DocumentTabKind | undefined,
  diffDrillModule: string | null | undefined
) {
  const onTapBackground = useCallback(() => {
    if (activeRunId && activeTabId) useTabsStore.getState().clearTabDimming(activeRunId, activeTabId);
  }, [activeRunId, activeTabId]);

  const onSelectRef = useCallback(
    (ref: EntityRef) => {
      if (!activeRunId || !activeTabId) return;
      if (activeTabKind === DOCUMENT_TAB_KINDS.DIFF && !diffDrillModule && ref.kind === "module") {
        useTabsStore.getState().setDiffDrillModule(activeRunId, activeTabId, ref.module);
        return;
      }
      useTabsStore.getState().setTabSelection(activeRunId, activeTabId, ref, true);
    },
    [activeRunId, activeTabId, activeTabKind, diffDrillModule]
  );

  const onDrillModule = useCallback(
    (modulePath: string) => {
      if (!activeRunId || !activeTabId) return;
      if (activeTabKind === DOCUMENT_TAB_KINDS.DIFF) {
        useTabsStore.getState().setDiffDrillModule(activeRunId, activeTabId, modulePath);
        return;
      }
      useTabsStore.getState().openModuleTasksTab(activeRunId, modulePath);
    },
    [activeRunId, activeTabId, activeTabKind]
  );

  const onToggleNamespace = useCallback(
    (ns: string) => {
      if (activeRunId && activeTabId) {
        useTabsStore.getState().toggleNamespaceCollapsed(activeRunId, activeTabId, ns);
      }
    },
    [activeRunId, activeTabId]
  );

  const onViewportChange = useCallback(
    (vp: ViewportSnapshot) => {
      if (activeRunId && activeTabId) useTabsStore.getState().saveTabViewport(activeRunId, activeTabId, vp);
    },
    [activeRunId, activeTabId]
  );

  return { onTapBackground, onSelectRef, onDrillModule, onToggleNamespace, onViewportChange };
}
