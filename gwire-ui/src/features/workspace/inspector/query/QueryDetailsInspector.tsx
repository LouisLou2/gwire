import { useTranslation } from "react-i18next";
import { GitBranch } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { EmptyState, ProvenanceBadge, Section } from "@/components/data/DataPrimitives";
import { BlastRadiusDetails } from "./BlastDetailsSection";
import { ConfigChipList } from "@/features/workspace/inspector/InspectorPrimitives";
import { useTabsStore, type DocumentTabInstance } from "@/store/tabsStore";
import { DOCUMENT_TAB_KINDS, type PathQueryResult } from "@/types";

export function QueryDetailsInspector({
  runId,
  tab
}: {
  runId: string;
  tab: DocumentTabInstance;
}) {
  const { t } = useTranslation();

  if (tab.queryLoading) {
    return <div className="p-4 text-xs text-(--text-muted)">{t("query.loading")}</div>;
  }
  if (tab.queryError) {
    return <div className="p-4 text-xs text-red-600 dark:text-red-400">{tab.queryError}</div>;
  }
  if (tab.kind === DOCUMENT_TAB_KINDS.WHY_PATH && tab.pathData) {
    return <WhyPathDetails runId={runId} result={tab.pathData} />;
  }
  if (tab.kind === DOCUMENT_TAB_KINDS.BLAST_RADIUS && tab.blastData) {
    return (
      <BlastRadiusDetails
        runId={runId}
        tab={tab}
        result={tab.blastData}
      />
    );
  }
  return null;
}

function WhyPathDetails({ runId, result }: { runId: string; result: PathQueryResult }) {
  const { t } = useTranslation();
  const locate = useTabsStore((s) => s.locate);
  const firstPath = result.paths[0] ?? [];
  const relationNotes = firstPath
    .map((step) => step.couplingRelationNote)
    .filter((note): note is string => Boolean(note));

  const directPullers = firstPath.filter((s) => s.moduleConfigs.length > 0 || (s.primaryConfigs?.length ?? 0) > 0);

  return (
    <div className="space-y-4 p-4 text-xs">
      <div className="space-y-1.5 border-b border-(--border) pb-3">
        <div className="flex items-center gap-1.5">
          <GitBranch className="h-3.5 w-3.5 text-blue-600 dark:text-blue-400" />
          <span className="font-semibold text-(--text-primary)">{t("query.whyPathTitle")}</span>
        </div>
        <div className="break-all font-mono-tabular text-(--text-secondary)">
          {result.from || t("query.requestedRootsLabel")} → {result.to}
        </div>
        {(!result.fromExists || !result.toExists || result.paths.length === 0) && (
          <EmptyState
            description={
              !result.toExists || !result.fromExists ? t("query.notFound") : t("query.noPathsFound")
            }
          />
        )}
      </div>

      {result.modulePaths && result.modulePaths.length > 0 && (
        <Section title={t("query.projectedModules")}>
          <div className="flex flex-wrap items-center gap-1 font-mono-tabular">
            {result.modulePaths[0].modules.map((mod, idx) => (
              <span key={`${mod}-${idx}`} className="inline-flex items-center gap-1">
                <button
                  type="button"
                  onClick={() => locate({ runId, kind: "module", module: mod })}
                  className="cursor-pointer rounded border border-(--border) bg-(--bg-surface) px-1.5 py-0.5 hover:border-(--border-strong)"
                >
                  {mod}
                </button>
                {idx < result.modulePaths![0].modules.length - 1 && (
                  <span className="text-(--text-muted)">→</span>
                )}
              </span>
            ))}
          </div>
        </Section>
      )}

      {relationNotes.length > 0 && (
        <Section title={t("query.relationNotesTitle")}>
          <div className="space-y-1.5">
            {relationNotes.map((note, idx) => (
              <div
                key={idx}
                className="rounded border border-amber-500/25 bg-amber-500/10 px-2.5 py-1.5 text-amber-800 dark:text-amber-200"
              >
                {note}
              </div>
            ))}
          </div>
        </Section>
      )}

      {directPullers.length > 0 && (
        <ConfigChipList
          title={t("query.directPullers", { count: directPullers.length })}
          primary={directPullers.map((step, idx) => {
            const cfgText = (step.primaryConfigs ?? step.moduleConfigs).join(", ");
            const full = `${step.edge.from} (${cfgText})`;
            return { key: `${idx}-${step.edge.from}`, label: full, title: full };
          })}
        />
      )}

      {firstPath.length > 0 && (
        <Section title={t("query.stepsTitle", { count: firstPath.length })}>
          <div className="gwire-list-card">
            {firstPath.map((step, idx) => (
              <div key={idx} className="space-y-1 px-2.5 py-2">
                <div className="gwire-mono-title">{step.edge.from}</div>
                <div className="gwire-mono-muted">→ {step.edge.to}</div>
                <div className="flex flex-wrap gap-1">
                  <Badge>{step.edge.type}</Badge>
                  <ProvenanceBadge provenance={step.edge.provenance} />
                </div>
              </div>
            ))}
          </div>
        </Section>
      )}
    </div>
  );
}
