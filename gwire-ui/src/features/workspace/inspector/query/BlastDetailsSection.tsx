import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Flame } from "lucide-react";
import { ProvenanceBadge } from "@/components/data/DataPrimitives";
import { RelationListCard } from "@/features/workspace/inspector/InspectorPrimitives";
import { moduleOfTaskPath } from "@/lib/entityIds";
import { useTabsStore, type DocumentTabInstance } from "@/store/tabsStore";
import { BLAST_GRANULARITIES, EDGE_PROVENANCES, type BlastRadiusResult } from "@/types";

export function BlastRadiusDetails({
  runId,
  tab,
  result
}: {
  runId: string;
  tab: DocumentTabInstance;
  result: BlastRadiusResult;
}) {
  const { t } = useTranslation();
  const openBlastRadiusTab = useTabsStore((s) => s.openBlastRadiusTab);
  const locate = useTabsStore((s) => s.locate);
  const [rootsExpanded, setRootsExpanded] = useState(false);
  const [tasksExpanded, setTasksExpanded] = useState(false);

  const activeGranularity = tab.blastGranularity ?? result.granularity ?? BLAST_GRANULARITIES.MODULE;
  const allImpacted = [
    ...result.observedImpactedTasks.map((path) => ({
      path,
      provenance: EDGE_PROVENANCES.OBSERVED
    })),
    ...result.inferredImpactedTasks.map((path) => ({
      path,
      provenance: EDGE_PROVENANCES.INFERRED
    }))
  ];

  return (
    <div className="space-y-4 p-4 text-xs">
      <div className="space-y-2 border-b border-(--border) pb-3">
        <div className="flex items-center justify-between gap-2">
          <span className="inline-flex items-center gap-1.5 font-semibold text-(--text-primary)">
            <Flame className="h-3.5 w-3.5 text-amber-600 dark:text-amber-400" />
            {t("query.blastTitle")}
          </span>
          <div className="gwire-segmented">
            {([BLAST_GRANULARITIES.MODULE, BLAST_GRANULARITIES.TASK] as const).map((g) => (
              <button
                key={g}
                type="button"
                onClick={() => void openBlastRadiusTab(runId, result.target, g, { pinned: true })}
                className={`cursor-pointer rounded px-2 py-0.5 text-xs ${
                  activeGranularity === g
                    ? "bg-(--accent) text-(--accent-fg)"
                    : "text-(--text-muted) hover:text-(--text-primary)"
                }`}
              >
                {g === "module" ? t("query.granularityModules") : t("query.granularityTasks")}
              </button>
            ))}
          </div>
        </div>
        <div className="break-all font-mono-tabular text-(--text-secondary)">{result.target}</div>
        <div className="text-(--text-muted)">
          {t("query.blastSummary", {
            modules: result.impactedModules.length,
            observed: result.observedImpactedTasks.length,
            inferred: result.inferredImpactedTasks.length
          })}
        </div>
      </div>

      <RelationListCard
        title={t("query.affectedRoots", { count: result.affectedRootTasks.length })}
        items={result.affectedRootTasks}
        defaultCount={6}
        expanded={rootsExpanded}
        onToggle={() => setRootsExpanded((v) => !v)}
        emptyText={t("inspector.noItems")}
        renderItem={(rootTask) => (
          <button
            key={rootTask}
            type="button"
            onClick={() => locate({ runId, kind: "task", taskPath: rootTask, module: moduleOfTaskPath(rootTask) })}
            className="block w-full cursor-pointer truncate px-2.5 py-1.5 text-left font-mono-tabular text-(--text-primary) hover:bg-(--bg-elevated)"
          >
            {rootTask}
          </button>
        )}
      />

      <RelationListCard
        title={t("query.impactedTasks", { count: allImpacted.length })}
        items={allImpacted}
        defaultCount={8}
        expanded={tasksExpanded}
        onToggle={() => setTasksExpanded((v) => !v)}
        emptyText={t("inspector.noItems")}
        renderItem={(item) => (
          <div
            key={`${item.provenance}-${item.path}`}
            className="flex items-center justify-between gap-2 px-2.5 py-1.5"
          >
            <span className="gwire-mono-title">{item.path}</span>
            <ProvenanceBadge provenance={item.provenance} />
          </div>
        )}
      />
    </div>
  );
}
