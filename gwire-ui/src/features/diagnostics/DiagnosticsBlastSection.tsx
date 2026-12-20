import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { Crosshair, Flame } from "lucide-react";
import { Button } from "@/components/ui/button";
import { VirtualList, type VirtualSortOption } from "@/components/ui/virtual-list";
import { ProvenanceBadge, Section } from "@/components/data/DataPrimitives";
import { useTabsStore } from "@/store/tabsStore";
import { EDGE_PROVENANCES, type HealthReport } from "@/types";

type FootprintSort = "module" | "task" | "name";

export function BlastFootprintSection({
  runId,
  health
}: {
  runId: string;
  health: HealthReport;
}) {
  const { t } = useTranslation();
  const openBlastRadiusTab = useTabsStore((s) => s.openBlastRadiusTab);
  const locate = useTabsStore((s) => s.locate);
  const [sortBy, setSortBy] = useState<FootprintSort>("module");
  const [query, setQuery] = useState("");

  const sortOptions: readonly VirtualSortOption<FootprintSort>[] = useMemo(
    () => [
      { id: "module", label: t("diagnostics.sortModPct") },
      { id: "task", label: t("diagnostics.sortTaskPct") },
      { id: "name", label: t("diagnostics.sortName") }
    ],
    [t]
  );

  const filteredSorted = useMemo(() => {
    const q = query.trim().toLowerCase();
    const copy = q
      ? health.blastRadiusFootprint.filter((r) => r.module.toLowerCase().includes(q))
      : [...health.blastRadiusFootprint];
    if (sortBy === "task") copy.sort((a, b) => b.impactedTaskPercent - a.impactedTaskPercent);
    else if (sortBy === "name") copy.sort((a, b) => a.module.localeCompare(b.module));
    else copy.sort((a, b) => b.impactedModulePercent - a.impactedModulePercent);
    return copy;
  }, [health.blastRadiusFootprint, sortBy, query]);

  const sortLabel =
    sortBy === "module"
      ? t("diagnostics.sortModPct")
      : sortBy === "task"
        ? t("diagnostics.sortTaskPct")
        : t("diagnostics.sortName");

  return (
    <Section
      title={t("diagnostics.blastFootprint", { count: health.blastRadiusFootprint.length })}
      icon={<Flame className="h-3.5 w-3.5" />}
      right={
        <span className="font-mono-tabular text-xs text-(--text-muted)">
          {t("diagnostics.sortedByHint", { field: sortLabel })}
        </span>
      }
    >
      <VirtualList
        items={filteredSorted}
        getItemKey={(row) => row.module}
        estimateSize={64}
        heightClass="h-[calc(100vh-14.5rem)] min-h-80"
        filterQuery={query}
        onFilterChange={setQuery}
        filterPlaceholder={t("common.filterPlaceholder")}
        countLabel={t("common.showingCount", {
          shown: filteredSorted.length,
          total: health.blastRadiusFootprint.length
        })}
        sortOptions={sortOptions}
        activeSort={sortBy}
        onSortChange={setSortBy}
        emptyText={query.trim() ? t("common.noMatches") : t("diagnostics.noneObserved")}
        renderItem={(row) => (
          <div className="gwire-list-row-wrap py-2.5">
            <div className="min-w-0 space-y-1">
              <button
                type="button"
                onClick={() => void openBlastRadiusTab(runId, row.module, "module")}
                className="cursor-pointer font-mono-tabular font-medium text-(--text-primary) hover:underline"
              >
                {row.module}
              </button>
              <div className="flex flex-wrap items-center gap-1.5 text-(--text-muted)">
                <span className="font-mono-tabular">
                  {row.impactedModuleCount} mod ({row.impactedModulePercent.toFixed(0)}%)
                </span>
                <span>·</span>
                <span className="font-mono-tabular">
                  {row.impactedTaskCount} tasks ({row.impactedTaskPercent.toFixed(0)}%)
                </span>
                <ProvenanceBadge provenance={EDGE_PROVENANCES.OBSERVED} count={row.observedTaskCount} />
                <ProvenanceBadge provenance={EDGE_PROVENANCES.INFERRED} count={row.inferredTaskCount} />
              </div>
            </div>

            <div className="flex shrink-0 items-center gap-1">
              <Button
                variant="default"
                onClick={() => void openBlastRadiusTab(runId, row.module, "module")}
              >
                <Flame className="h-3.5 w-3.5" />
                {t("diagnostics.openBlast")}
              </Button>
              <Button
                variant="ghost"
                size="icon"
                title={t("inspector.locateOnCanvas")}
                onClick={() => locate({ runId, kind: "module", module: row.module })}
              >
                <Crosshair className="h-3.5 w-3.5" />
              </Button>
            </div>
          </div>
        )}
      />
    </Section>
  );
}
