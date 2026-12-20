import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { AlertTriangle, CheckCircle2, GitCompareArrows, Minus, Plus } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { EmptyState } from "@/components/data/DataPrimitives";
import { RelationListCard } from "@/features/workspace/inspector/InspectorPrimitives";
import { analyzeGraphDiff } from "@/features/graph/builders/diffGraphBuilder";
import { moduleOfTaskPath } from "@/lib/entityIds";
import { useTabsStore, type DocumentTabInstance } from "@/store/tabsStore";
import { DIFF_STATUSES, type UiSnapshotPayload } from "@/types";

export function StructuredDiffInspector({
  runId,
  payload,
  tab
}: {
  runId: string;
  payload: UiSnapshotPayload;
  tab: DocumentTabInstance;
}) {
  const { t } = useTranslation();
  const setDiffDrillModule = useTabsStore((s) => s.setDiffDrillModule);
  const [modulesExpanded, setModulesExpanded] = useState(false);
  const [addedExpanded, setAddedExpanded] = useState(false);
  const [removedExpanded, setRemovedExpanded] = useState(false);
  const [cascadingExpanded, setCascadingExpanded] = useState(false);

  const diff = tab.diffData;

  const summary = useMemo(() => {
    if (!diff) return null;
    return analyzeGraphDiff(payload, diff);
  }, [payload, diff]);

  if (tab.queryLoading) {
    return (
      <div className="p-4 text-xs text-(--text-muted)">{t("diff.loading")}</div>
    );
  }

  if (tab.queryError || !diff || !summary) {
    return (
      <div className="p-4">
        <EmptyState tone="error" description={tab.queryError ?? t("diff.unavailable")} />
      </div>
    );
  }

  const changedModules = summary.moduleDeltas.filter(
    (m) => m.status !== DIFF_STATUSES.UNCHANGED
  );
  const warnings = diff.structuredWarnings ?? [];

  if (
    changedModules.length === 0 &&
    diff.addedNodes.length === 0 &&
    diff.removedNodes.length === 0 &&
    diff.addedEdges.length === 0 &&
    diff.removedEdges.length === 0 &&
    warnings.length === 0
  ) {
    return (
      <div className="p-4">
        <EmptyState
          tone="success"
          icon={<CheckCircle2 className="h-4 w-4 shrink-0" />}
          description={t("diff.noChanges")}
        />
      </div>
    );
  }

  return (
    <div className="space-y-4 p-4 text-xs">
      <div className="flex flex-wrap gap-1.5 border-b border-(--border) pb-3">
        <Badge variant="observed">
          {t("diff.modulesDelta", {
            add: summary.addedModuleCount,
            del: summary.removedModuleCount,
            mod: summary.modifiedModuleCount
          })}
        </Badge>
        <Badge>
          {t("diff.tasksDelta", {
            add: diff.addedNodes.length,
            del: diff.removedNodes.length
          })}
        </Badge>
        <Badge>
          {t("diff.edgesDelta", {
            add: diff.addedEdges.length,
            del: diff.removedEdges.length
          })}
        </Badge>
        <Badge variant="inferred">
          {t("diff.cascadingCount", { count: summary.cascadingEntryEdges.length })}
        </Badge>
      </div>

      {warnings.length > 0 && (
        <div className="space-y-1.5 rounded-md border border-amber-500/35 bg-amber-500/10 p-3 text-amber-800 dark:text-amber-200">
          <div className="flex items-center gap-1.5 font-semibold">
            <AlertTriangle className="h-3.5 w-3.5 shrink-0" />
            <span>{t("diff.warningTitle")}</span>
          </div>
          {warnings.map((w, idx) => (
            <div key={`${w.kind}-${idx}`} className="space-y-0.5">
              <Badge variant="inferred">{w.kind}</Badge>
              <div>{w.message}</div>
            </div>
          ))}
        </div>
      )}

      <RelationListCard
        title={t("diff.changedModulesTitle", { count: changedModules.length })}
        icon={<GitCompareArrows className="h-3.5 w-3.5" />}
        items={changedModules}
        defaultCount={8}
        expanded={modulesExpanded}
        onToggle={() => setModulesExpanded((v) => !v)}
        emptyText={t("inspector.noItems")}
        renderItem={(m) => (
          <button
            key={m.module}
            type="button"
            onClick={() => setDiffDrillModule(runId, tab.id, m.module)}
            className="gwire-list-row"
          >
            <span className="truncate font-mono-tabular font-medium text-(--text-primary)">
              {m.module}
            </span>
            <span className="shrink-0 font-mono-tabular text-(--text-secondary)">
              +{m.addedTasks} / -{m.removedTasks}
            </span>
          </button>
        )}
      />

      <RelationListCard
        title={t("diff.cascadingTitle", { count: summary.cascadingEntryEdges.length })}
        items={summary.cascadingEntryEdges}
        defaultCount={6}
        expanded={cascadingExpanded}
        onToggle={() => setCascadingExpanded((v) => !v)}
        emptyText={t("inspector.noItems")}
        renderItem={(edge, idx) => (
          <button
            key={`${idx}-${edge.from}-${edge.to}`}
            type="button"
            onClick={() => setDiffDrillModule(runId, tab.id, moduleOfTaskPath(edge.from))}
            className="w-full cursor-pointer px-2.5 py-2 text-left hover:bg-(--bg-elevated)"
          >
            <div className="gwire-mono-title">{edge.from}</div>
            <div className="gwire-mono-muted">→ {edge.to}</div>
          </button>
        )}
      />

      <RelationListCard
        title={t("diff.addedNodesTitle", { count: diff.addedNodes.length })}
        icon={<Plus className="h-3.5 w-3.5 text-emerald-600 dark:text-emerald-400" />}
        items={diff.addedNodes}
        defaultCount={6}
        expanded={addedExpanded}
        onToggle={() => setAddedExpanded((v) => !v)}
        emptyText={t("inspector.noItems")}
        renderItem={(node) => (
          <button
            key={node.path}
            type="button"
            onClick={() => setDiffDrillModule(runId, tab.id, node.module)}
            className="block w-full cursor-pointer truncate px-2.5 py-1.5 text-left font-mono-tabular text-emerald-700 hover:bg-(--bg-elevated) dark:text-emerald-300"
          >
            + {node.path}
          </button>
        )}
      />

      <RelationListCard
        title={t("diff.removedNodesTitle", { count: diff.removedNodes.length })}
        icon={<Minus className="h-3.5 w-3.5 text-rose-600 dark:text-rose-400" />}
        items={diff.removedNodes}
        defaultCount={6}
        expanded={removedExpanded}
        onToggle={() => setRemovedExpanded((v) => !v)}
        emptyText={t("inspector.noItems")}
        renderItem={(node) => (
          <button
            key={node.path}
            type="button"
            onClick={() => setDiffDrillModule(runId, tab.id, node.module)}
            className="block w-full cursor-pointer truncate px-2.5 py-1.5 text-left font-mono-tabular text-rose-700 hover:bg-(--bg-elevated) dark:text-rose-300"
          >
            - {node.path}
          </button>
        )}
      />
    </div>
  );
}
