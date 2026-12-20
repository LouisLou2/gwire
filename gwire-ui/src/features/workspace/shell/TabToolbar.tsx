import { useTranslation } from "react-i18next";
import {
  ArrowDownUp,
  ArrowLeftRight,
  Crosshair,
  Info,
  Lock,
  Maximize2,
  RefreshCw,
  Unlock,
  X,
  ZoomIn,
  ZoomOut
} from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  DiffBaselineSummary,
  DiffFilterControls,
  ModulesFilterControls,
  ModuleTasksFilterControls
} from "./TabToolbarControls";
import type { ModulesTabMetrics } from "@/features/graph/builders/modulesGraphBuilder";
import type { ModuleTasksTabMetrics } from "@/features/graph/builders/moduleTasksGraphBuilder";
import { useTabsStore, type DocumentTabInstance } from "@/store/tabsStore";
import { DOCUMENT_TAB_KINDS, type SubgraphMetrics } from "@/types";

interface TabToolbarProps {
  runId: string;
  tab: DocumentTabInstance;
  metrics: SubgraphMetrics;
  onZoomIn: () => void;
  onZoomOut: () => void;
  onFit: () => void;
  onLocateSelection: () => void;
}

export function TabToolbar({
  runId,
  tab,
  metrics,
  onZoomIn,
  onZoomOut,
  onFit,
  onLocateSelection
}: TabToolbarProps) {
  const { t } = useTranslation();
  const updateTabFilters = useTabsStore((s) => s.updateTabFilters);
  const triggerRelayout = useTabsStore((s) => s.triggerRelayout);
  const applyTabHighlightOverlay = useTabsStore((s) => s.applyTabHighlightOverlay);

  const isModulesTab = tab.kind === DOCUMENT_TAB_KINDS.MODULES;
  const isModuleTasksTab = tab.kind === DOCUMENT_TAB_KINDS.MODULE_TASKS;
  const isDiffTab = tab.kind === DOCUMENT_TAB_KINDS.DIFF;
  const isFocusQueryTab =
    tab.kind === DOCUMENT_TAB_KINDS.WHY_PATH || tab.kind === DOCUMENT_TAB_KINDS.BLAST_RADIUS;
  const modMetrics = isModulesTab ? (metrics as ModulesTabMetrics) : null;

  return (
    <div className="gwire-toolbar h-10 shrink-0 overflow-x-auto bg-(--bg-elevated)/60">
      <div className="flex shrink-0 items-center gap-2">
        {isDiffTab ? (
          <DiffBaselineSummary runId={runId} tab={tab} />
        ) : (
          <span className="font-mono-tabular text-(--text-secondary)">
            {isFocusQueryTab
              ? t("canvas.metricsFocus", {
                  nodes: metrics.internalNodes + metrics.externalTasks,
                  edges: metrics.edges
                })
              : isModulesTab
                ? modMetrics && modMetrics.hiddenTransitiveEdges > 0
                  ? t("canvas.metricsModulesHidden", {
                      nodes: metrics.internalNodes,
                      edges: metrics.edges,
                      hidden: modMetrics.hiddenTransitiveEdges
                    })
                  : t("canvas.metricsModules", {
                      nodes: metrics.internalNodes,
                      edges: metrics.edges
                    })
                : t("canvas.metricsModule", {
                    internal: metrics.internalNodes,
                    stubs: metrics.externalStubs,
                    tasks: metrics.externalTasks,
                    edges: metrics.edges
                  })}
          </span>
        )}

        {modMetrics && modMetrics.hiddenNonMainModulePairs > 0 && (
          <span
            title={t("canvas.hiddenNonMainTooltip", { count: modMetrics.hiddenNonMainModulePairs })}
            className="inline-flex items-center gap-1 rounded border border-(--border) bg-(--bg-surface) px-1.5 py-0.5 font-mono-tabular text-xs text-(--text-muted)"
          >
            <Info className="h-3 w-3" />
            {t("canvas.hiddenNonMainBadge", { count: modMetrics.hiddenNonMainModulePairs })}
          </span>
        )}

        {(isModulesTab || isModuleTasksTab) && tab.highlightOverlay && (
          <button
            type="button"
            title={t("canvas.clearHighlight")}
            onClick={() => applyTabHighlightOverlay(runId, tab.id, null)}
            className="inline-flex cursor-pointer items-center gap-1 rounded border border-blue-500/35 bg-blue-500/10 px-1.5 py-0.5 font-mono-tabular text-xs text-blue-700 hover:bg-blue-500/20 dark:text-blue-300"
          >
            <span className="max-w-44 truncate">{tab.highlightOverlay.title}</span>
            <X className="h-3 w-3 shrink-0" />
          </button>
        )}
      </div>

      <div className="flex shrink-0 items-center gap-1.5">
        {isDiffTab ? (
          <DiffFilterControls runId={runId} tab={tab} />
        ) : isModulesTab && modMetrics ? (
          <ModulesFilterControls runId={runId} tab={tab} metrics={modMetrics} />
        ) : isModuleTasksTab ? (
          <ModuleTasksFilterControls
            runId={runId}
            tab={tab}
            metrics={metrics as ModuleTasksTabMetrics}
          />
        ) : null}

        <div className="mx-0.5 h-4 w-px bg-(--border)" />

        <Button
          variant="default"
          title={t("canvas.toggleDirection")}
          onClick={() =>
            updateTabFilters(runId, tab.id, {
              layoutDirection: tab.filters.layoutDirection === "LR" ? "TB" : "LR"
            })
          }
        >
          {tab.filters.layoutDirection === "LR" ? (
            <ArrowLeftRight className="h-3.5 w-3.5" />
          ) : (
            <ArrowDownUp className="h-3.5 w-3.5" />
          )}
          <span className="font-mono-tabular">{tab.filters.layoutDirection}</span>
        </Button>

        <Button
          variant={tab.filters.autoungrabifyLock ? "primary" : "default"}
          size="icon"
          title={t("canvas.dragLockTooltip")}
          onClick={() =>
            updateTabFilters(runId, tab.id, {
              autoungrabifyLock: !tab.filters.autoungrabifyLock
            })
          }
        >
          {tab.filters.autoungrabifyLock ? (
            <Lock className="h-3.5 w-3.5" />
          ) : (
            <Unlock className="h-3.5 w-3.5" />
          )}
        </Button>

        <Button
          variant="default"
          title={t("canvas.relayout")}
          onClick={() => triggerRelayout(runId, tab.id)}
        >
          <RefreshCw className="h-3.5 w-3.5" />
          <span>{t("canvas.relayout")}</span>
        </Button>

        <div className="mx-0.5 h-4 w-px bg-(--border)" />

        <Button size="icon" variant="ghost" title={t("canvas.zoomIn")} onClick={onZoomIn}>
          <ZoomIn className="h-3.5 w-3.5" />
        </Button>
        <Button size="icon" variant="ghost" title={t("canvas.zoomOut")} onClick={onZoomOut}>
          <ZoomOut className="h-3.5 w-3.5" />
        </Button>
        <Button size="icon" variant="ghost" title={t("canvas.fit")} onClick={onFit}>
          <Maximize2 className="h-3.5 w-3.5" />
        </Button>
        {tab.selectedRef && (
          <Button
            size="icon"
            variant="ghost"
            title={t("canvas.locateSelection")}
            onClick={onLocateSelection}
          >
            <Crosshair className="h-3.5 w-3.5" />
          </Button>
        )}
      </div>
    </div>
  );
}
