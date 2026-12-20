import { lazy, Suspense, useEffect, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { Button } from "@/components/ui/button";
import { GraphCanvas, type GraphCanvasHandle } from "@/features/graph/canvas/GraphCanvas";
import { useActiveTabGraph } from "@/features/graph/canvas/useActiveTabGraph";
import { useTabCanvasCallbacks } from "@/features/graph/canvas/useTabCanvasCallbacks";
import { DocumentTabBar } from "@/features/workspace/shell/DocumentTabBar";
import { InspectorShell } from "@/features/workspace/inspector/InspectorShell";
import { ProjectModulesTree } from "@/features/workspace/rail/ProjectModulesTree";
import { NodeContextMenu } from "@/features/workspace/menus/NodeContextMenu";
import { CrossRunNoticeBanner, StaleBanner } from "@/features/workspace/shell/StaleBanner";
import { TabToolbar } from "@/features/workspace/shell/TabToolbar";
import { TopBar } from "@/features/workspace/shell/TopBar";
import { WorkspaceLayout } from "@/features/workspace/shell/WorkspaceLayout";
import { usePrefsStore } from "@/store/prefsStore";
import { useRunsStore } from "@/store/runsStore";
import { useSurfaceStore } from "@/store/surfaceStore";
import { useTabsStore } from "@/store/tabsStore";
import { useWorkspaceLifecycle } from "@/store/useWorkspaceLifecycle";
import { WORKSPACE_SURFACES } from "@/types";
import type { ModulesTabMetrics } from "@/features/graph/builders/modulesGraphBuilder";

const CommandPalette = lazy(() =>
  import("@/features/command-palette/CommandPalette").then((m) => ({ default: m.CommandPalette }))
);
const DiagnosticsTab = lazy(() =>
  import("@/features/diagnostics/DiagnosticsTab").then((m) => ({ default: m.DiagnosticsTab }))
);
const LiveRunWorkspace = lazy(() =>
  import("@/features/live-run/LiveRunWorkspace").then((m) => ({ default: m.LiveRunWorkspace }))
);

export function App() {
  const { t } = useTranslation();
  const canvasRef = useRef<GraphCanvasHandle>(null);

  const resolvedTheme = usePrefsStore((s) => s.resolvedTheme);
  const fontScale = usePrefsStore((s) => s.prefs.fontScale ?? 100);
  const syncSystemTheme = usePrefsStore((s) => s.syncSystemTheme);

  const activeSurface = useSurfaceStore((s) => s.activeSurface);
  const activeRunId = useRunsStore((s) => s.activeRunId);
  const payload = useRunsStore((s) =>
    s.activeRunId ? s.runsById[s.activeRunId]?.snapshot ?? null : null
  );
  const status = useRunsStore((s) => s.status);
  const loading = useRunsStore((s) => s.loading);
  const loadError = useRunsStore((s) => s.loadError);
  const refreshing = useRunsStore((s) => s.refreshing);
  const paletteOpen = useRunsStore((s) => s.paletteOpen);
  const notice = useRunsStore((s) => s.notice);
  const setPaletteOpen = useRunsStore((s) => s.setPaletteOpen);
  const refreshActiveRun = useRunsStore((s) => s.refreshActiveRun);
  const switchRun = useRunsStore((s) => s.switchRun);
  const dismissNotice = useRunsStore((s) => s.dismissNotice);

  const runTabs = useTabsStore((s) => (activeRunId ? s.byRunId[activeRunId] : undefined));
  const contextMenu = useTabsStore((s) => s.contextMenu);
  const openContextMenu = useTabsStore((s) => s.openContextMenu);
  const closeContextMenu = useTabsStore((s) => s.closeContextMenu);
  const activeTab = runTabs ? runTabs.tabs[runTabs.activeTabId] : undefined;
  const activeTabId = activeTab?.id;
  const activeTabKind = activeTab?.kind;
  const diffDrillModule = activeTab?.diffDrillModule;
  const [hasOpenedPalette, setHasOpenedPalette] = useState(false);

  useEffect(() => {
    if (paletteOpen) setHasOpenedPalette(true);
  }, [paletteOpen]);

  const locateNonce =
    runTabs?.locateRequest && activeTab && runTabs.locateRequest.tabId === activeTab.id
      ? runTabs.locateRequest.nonce
      : 0;

  useWorkspaceLifecycle(Boolean(payload), syncSystemTheme);

  const { builtGraph, layoutKey } = useActiveTabGraph(payload, activeTab, fontScale);
  const {
    onTapBackground: handleTapBackground,
    onSelectRef: handleSelectRef,
    onDrillModule: handleDrillModule,
    onToggleNamespace: handleToggleNamespace,
    onViewportChange: handleViewportChange
  } = useTabCanvasCallbacks(activeRunId, activeTabId, activeTabKind, diffDrillModule);

  if (loading) {
    return (
      <div className="flex h-full items-center justify-center bg-(--bg-canvas) text-xs text-(--text-muted)">
        {t("app.loading")}
      </div>
    );
  }

  if (!activeRunId || !payload || !activeTab || !builtGraph) {
    return (
      <div className="flex h-full flex-col items-center justify-center gap-3 bg-(--bg-canvas) p-6 text-xs">
        <div className="font-semibold text-(--text-primary)">{t("app.loadError")}</div>
        {loadError && <div className="font-mono-tabular text-red-500">{loadError}</div>}
        <Button variant="primary" onClick={() => void useRunsStore.getState().loadInitial()}>
          {t("app.retry")}
        </Button>
      </div>
    );
  }

  const isArchitecture = activeSurface === WORKSPACE_SURFACES.ARCHITECTURE;
  const availableNamespaces =
    (builtGraph.metrics as Partial<ModulesTabMetrics>).availableNamespaces ?? [];

  return (
    <div className="flex h-full flex-col bg-(--bg-canvas) text-(--text-primary)">
      <TopBar />

      <StaleBanner
        status={status}
        refreshing={refreshing}
        onRefresh={() => void refreshActiveRun()}
      />

      <CrossRunNoticeBanner
        notice={notice}
        activeRunId={activeRunId}
        onSwitchRun={(id) => void switchRun(id)}
        onDismiss={dismissNotice}
      />

      <WorkspaceLayout
        showLeftRail={isArchitecture}
        leftRail={
          <aside className="gwire-panel border-r border-(--border)">
            <ProjectModulesTree />
          </aside>
        }
        center={
          <main className="flex h-full min-w-0 flex-col overflow-hidden">
            {isArchitecture ? (
              <>
                <DocumentTabBar />
                <TabToolbar
                  runId={activeRunId}
                  tab={activeTab}
                  metrics={builtGraph.metrics}
                  onZoomIn={() => canvasRef.current?.zoomIn()}
                  onZoomOut={() => canvasRef.current?.zoomOut()}
                  onFit={() => canvasRef.current?.fit()}
                  onLocateSelection={() => canvasRef.current?.locateSelection()}
                />
                <div className="relative min-h-0 flex-1">
                  <GraphCanvas
                    ref={canvasRef}
                    tabId={activeTab.id}
                    tabKind={activeTab.kind}
                    runId={activeRunId}
                    elements={builtGraph.elements}
                    layoutKey={layoutKey}
                    relayoutNonce={activeTab.relayoutNonce}
                    layoutDirection={activeTab.filters.layoutDirection}
                    resolvedTheme={resolvedTheme}
                    fontScale={fontScale}
                    selectedRef={activeTab.selectedRef}
                    canvasDimmed={activeTab.canvasDimmed}
                    externalNodeMode={activeTab.filters.externalNodeMode}
                    autoungrabifyLock={activeTab.filters.autoungrabifyLock}
                    highlightOverlay={activeTab.highlightOverlay}
                    savedViewport={activeTab.viewport}
                    locateNonce={locateNonce}
                    onTapBackground={handleTapBackground}
                    onSelectRef={handleSelectRef}
                    onDrillModule={handleDrillModule}
                    onToggleNamespace={handleToggleNamespace}
                    onContextMenuNode={openContextMenu}
                    onViewportChange={handleViewportChange}
                  />
                </div>
              </>
            ) : activeSurface === WORKSPACE_SURFACES.DIAGNOSTICS ? (
              <div className="min-h-0 flex-1">
                <Suspense fallback={<div className="gwire-empty-center">{t("diagnostics.loading")}</div>}>
                  <DiagnosticsTab runId={activeRunId} tab={activeTab} />
                </Suspense>
              </div>
            ) : (
              <div className="min-h-0 flex-1">
                <Suspense fallback={<div className="gwire-empty-center">{t("trace.loading")}</div>}>
                  <LiveRunWorkspace runId={activeRunId} />
                </Suspense>
              </div>
            )}
          </main>
        }
        inspector={
          <InspectorShell
            runId={activeRunId}
            payload={payload}
            activeTab={activeTab}
            selectedRef={activeTab.selectedRef}
            isArchitecture={isArchitecture}
          />
        }
      />

      <NodeContextMenu
        menu={contextMenu}
        activeTabId={activeTab.id}
        activeRunId={activeRunId}
        availableNamespaces={availableNamespaces}
        onClose={closeContextMenu}
      />
      {hasOpenedPalette && (
        <Suspense fallback={null}>
          <CommandPalette
            open={paletteOpen}
            onOpenChange={setPaletteOpen}
            runId={activeRunId}
            payload={payload}
          />
        </Suspense>
      )}
    </div>
  );
}

export default App;
