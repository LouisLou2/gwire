import { useTranslation } from "react-i18next";
import { Anchor, ArrowLeft, FolderClosed, FolderOpen } from "lucide-react";
import { Button } from "@/components/ui/button";
import type { ModulesTabMetrics } from "@/features/graph/builders/modulesGraphBuilder";
import type { ModuleTasksTabMetrics } from "@/features/graph/builders/moduleTasksGraphBuilder";
import { useRunsStore } from "@/store/runsStore";
import { useTabsStore, type DocumentTabInstance } from "@/store/tabsStore";
import { EXTERNAL_NODE_MODES, type ExternalNodeMode } from "@/types";

export function ModulesFilterControls({
  runId,
  tab,
  metrics
}: {
  runId: string;
  tab: DocumentTabInstance;
  metrics: ModulesTabMetrics;
}) {
  const { t } = useTranslation();
  const updateTabFilters = useTabsStore((s) => s.updateTabFilters);
  const setAllNamespacesCollapsed = useTabsStore((s) => s.setAllNamespacesCollapsed);

  const allCollapsed =
    metrics.availableNamespaces.length > 0 &&
    metrics.availableNamespaces.every((ns) => tab.filters.collapsedNamespaces.includes(ns));

  return (
    <>
      <Button
        variant={tab.filters.hideTransitiveEdges ? "primary" : "default"}
        onClick={() =>
          updateTabFilters(runId, tab.id, {
            hideTransitiveEdges: !tab.filters.hideTransitiveEdges
          })
        }
      >
        {tab.filters.hideTransitiveEdges ? t("canvas.hideTransitive") : t("canvas.showAllEdges")}
      </Button>

      {metrics.availableNamespaces.length > 0 && (
        <Button
          variant="default"
          title={allCollapsed ? t("canvas.expandNamespaces") : t("canvas.collapseNamespaces")}
          onClick={() =>
            setAllNamespacesCollapsed(
              runId,
              tab.id,
              allCollapsed ? [] : metrics.availableNamespaces
            )
          }
        >
          {allCollapsed ? (
            <FolderOpen className="h-3.5 w-3.5" />
          ) : (
            <FolderClosed className="h-3.5 w-3.5" />
          )}
          <span>
            {allCollapsed ? t("canvas.expandNamespaces") : t("canvas.collapseNamespaces")}
          </span>
        </Button>
      )}
    </>
  );
}

export function ModuleTasksFilterControls({
  runId,
  tab,
  metrics
}: {
  runId: string;
  tab: DocumentTabInstance;
  metrics: ModuleTasksTabMetrics;
}) {
  const { t } = useTranslation();
  const updateTabFilters = useTabsStore((s) => s.updateTabFilters);

  const modeLabels: Record<ExternalNodeMode, string> = {
    internal: t("canvas.modeInternal"),
    stubs: t("canvas.modeStubs"),
    all: t("canvas.modeAll")
  };

  return (
    <>
      <div className="flex items-center rounded-md border border-(--border) bg-(--bg-surface) p-0.5">
        {EXTERNAL_NODE_MODES.map((mode) => (
          <button
            key={mode}
            type="button"
            onClick={() => updateTabFilters(runId, tab.id, { externalNodeMode: mode })}
            className={`cursor-pointer rounded px-2 py-0.5 text-xs font-medium transition-colors ${
              tab.filters.externalNodeMode === mode
                ? "bg-(--accent) text-(--accent-fg)"
                : "text-(--text-muted) hover:text-(--text-primary)"
            }`}
          >
            {modeLabels[mode]}
          </button>
        ))}
      </div>

      <Button
        variant={tab.filters.showLifecycleAnchors ? "primary" : "default"}
        onClick={() =>
          updateTabFilters(runId, tab.id, {
            showLifecycleAnchors: !tab.filters.showLifecycleAnchors
          })
        }
        title={t("canvas.lifecycleAnchorsTooltip")}
      >
        <Anchor className="h-3.5 w-3.5" />
        <span>
          {t("canvas.lifecycleAnchors", {
            count: metrics.hiddenLifecycleAnchors
          })}
        </span>
      </Button>
    </>
  );
}

export function DiffBaselineSummary({
  runId,
  tab
}: {
  runId: string;
  tab: DocumentTabInstance;
}) {
  const { t } = useTranslation();
  const baseRun = useRunsStore((s) =>
    tab.diffBaselineRunId ? s.runsById[tab.diffBaselineRunId] : undefined
  );
  const currRun = useRunsStore((s) => s.runsById[runId]);
  const setDiffDrillModule = useTabsStore((s) => s.setDiffDrillModule);

  const baseLabel = baseRun?.meta.gitShortSha
    ? `@${baseRun.meta.gitShortSha}`
    : tab.diffBaselineRunId?.slice(0, 8) ?? "-";
  const currLabel = currRun?.meta.gitShortSha ? `@${currRun.meta.gitShortSha}` : runId.slice(0, 8);

  return (
    <div className="flex items-center gap-2">
      <span className="rounded border border-(--border) bg-(--bg-surface) px-2 py-0.5 font-mono-tabular text-xs font-medium text-(--text-primary)">
        {t("diff.baselineHeader", { baseline: baseLabel, current: currLabel })}
      </span>
      {tab.diffDrillModule && (
        <button
          type="button"
          onClick={() => setDiffDrillModule(runId, tab.id, null)}
          className="inline-flex cursor-pointer items-center gap-1 rounded border border-(--border) bg-(--bg-surface) px-2 py-0.5 text-xs text-(--text-secondary) hover:border-(--border-strong) hover:text-(--text-primary)"
        >
          <ArrowLeft className="h-3 w-3" />
          <span>{t("diff.allModulesBreadcrumb")}</span>
          <span className="font-mono-tabular font-semibold text-(--text-primary)">
            ({tab.diffDrillModule})
          </span>
        </button>
      )}
    </div>
  );
}

export function DiffFilterControls({
  runId,
  tab
}: {
  runId: string;
  tab: DocumentTabInstance;
}) {
  const { t } = useTranslation();
  const updateTabFilters = useTabsStore((s) => s.updateTabFilters);
  return (
    <Button
      variant={tab.filters.hideUnchanged ? "primary" : "default"}
      onClick={() => updateTabFilters(runId, tab.id, { hideUnchanged: !tab.filters.hideUnchanged })}
    >
      {t("diff.hideUnchanged")}
    </Button>
  );
}
