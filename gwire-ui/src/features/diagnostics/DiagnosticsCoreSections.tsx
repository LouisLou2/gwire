import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { CheckCircle2, Crosshair, RefreshCw, ShieldAlert } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { VirtualList } from "@/components/ui/virtual-list";
import { EmptyState, Section } from "@/components/data/DataPrimitives";
import { useTabsStore } from "@/store/tabsStore";
import type { HealthReport, ModuleCouplingSummary, ModuleDependencyEdge } from "@/types";

export function ModuleCyclesSection({
  runId,
  health,
  couplings = [],
  moduleEdges = []
}: {
  runId: string;
  health: HealthReport;
  couplings?: readonly ModuleCouplingSummary[];
  moduleEdges?: readonly ModuleDependencyEdge[];
}) {
  const { t } = useTranslation();
  const locate = useTabsStore((s) => s.locate);
  const cycles = health.moduleCycles ?? [];
  const activeCount = health.totalModules;
  const repoCount = health.totalEvaluatedProjects ?? health.totalModules;

  return (
    <Section
      title={t("diagnostics.cyclesTitle", { count: cycles.length })}
      icon={
        cycles.length === 0 ? (
          <CheckCircle2 className="h-3.5 w-3.5 text-emerald-600 dark:text-emerald-400" />
        ) : (
          <RefreshCw className="h-3.5 w-3.5 text-amber-600 dark:text-amber-400" />
        )
      }
      right={
        <span className="font-mono-tabular text-xs text-(--text-muted)">
          {t("diagnostics.scopeActiveVsRepo", { active: activeCount, repo: repoCount })}
        </span>
      }
    >
      {cycles.length === 0 ? (
        <EmptyState description={t("diagnostics.cyclesClean")} />
      ) : (
        <div className="space-y-2">
          <div className="gwire-list-card">
            {cycles.map((cycle, idx) => {
              const hops = cycle.map((fromMod, mIdx) => {
                const toMod = cycle[(mIdx + 1) % cycle.length];
                const inGraph = couplings.some((c) => c.fromModule === fromMod && c.toModule === toMod);
                const decls = moduleEdges.filter((e) => e.fromModule === fromMod && e.toModule === toMod);
                const cfgs = decls.map((d) => `${d.configName}${d.scope ? ` [${d.scope}]` : ""}`).slice(0, 3);
                return { fromMod, toMod, inGraph, cfgs };
              });
              return (
                <div key={`${idx}-${cycle.join("->")}`} className="space-y-1.5 px-3 py-2.5 text-xs">
                  <div className="flex flex-wrap items-center gap-1.5">
                    {cycle.map((mod, mIdx) => (
                      <span key={`${mod}-${mIdx}`} className="inline-flex items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() => locate({ runId, kind: "module", module: mod })}
                          className="cursor-pointer font-mono-tabular font-medium text-(--text-primary) underline decoration-(--border-strong) underline-offset-2 hover:text-blue-600 dark:hover:text-blue-400"
                        >
                          {mod}
                        </button>
                        {mIdx < cycle.length - 1 && <span className="text-(--text-muted)">→</span>}
                      </span>
                    ))}
                    <span className="text-(--text-muted)">→ {cycle[0]}</span>
                  </div>
                  <div className="flex flex-wrap gap-1.5">
                    {hops.map((hop) => (
                      <Badge
                        key={`${hop.fromMod}->${hop.toMod}`}
                        variant={hop.inGraph ? "observed" : "declared"}
                      >
                        {hop.fromMod} → {hop.toMod} (
                        {hop.inGraph ? t("diagnostics.cyclesEdgeActive") : t("diagnostics.cyclesEdgeRepo")}
                        {hop.cfgs.length > 0 ? `: ${hop.cfgs.join(", ")}` : ""})
                      </Badge>
                    ))}
                  </div>
                </div>
              );
            })}
          </div>
          <p className="text-xs text-(--text-muted)">{t("diagnostics.cyclesOutOfGraphNote")}</p>
        </div>
      )}
    </Section>
  );
}

export function ApiExposureSection({
  runId,
  health
}: {
  runId: string;
  health: HealthReport;
}) {
  const { t } = useTranslation();
  const inspect = useTabsStore((s) => s.inspect);
  const locate = useTabsStore((s) => s.locate);
  const [query, setQuery] = useState("");

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return health.apiExposures;
    return health.apiExposures.filter(
      (item) =>
        item.fromModule.toLowerCase().includes(q) ||
        item.toModule.toLowerCase().includes(q) ||
        item.apiConfigs.some((c) => c.toLowerCase().includes(q))
    );
  }, [health.apiExposures, query]);

  return (
    <Section
      title={t("diagnostics.apiExposure", { count: health.apiExposures.length })}
      icon={<ShieldAlert className="h-3.5 w-3.5" />}
    >
      <VirtualList
        items={filtered}
        getItemKey={(item) => `${item.fromModule}->${item.toModule}`}
        estimateSize={66}
        heightClass="h-[calc(100vh-14.5rem)] min-h-80"
        filterQuery={query}
        onFilterChange={setQuery}
        filterPlaceholder={t("common.filterPlaceholder")}
        countLabel={t("common.showingCount", {
          shown: filtered.length,
          total: health.apiExposures.length
        })}
        emptyText={query.trim() ? t("common.noMatches") : t("diagnostics.noneObserved")}
        renderItem={(item) => (
          <div className="gwire-list-row-wrap py-2.5">
            <div className="min-w-0 space-y-1">
              <div className="flex flex-wrap items-center gap-1.5 font-mono-tabular font-medium text-(--text-primary)">
                <button
                  type="button"
                  onClick={() => locate({ runId, kind: "module", module: item.fromModule })}
                  className="cursor-pointer hover:underline"
                >
                  {item.fromModule}
                </button>
                <span className="text-(--text-muted)">→</span>
                <button
                  type="button"
                  onClick={() => locate({ runId, kind: "module", module: item.toModule })}
                  className="cursor-pointer hover:underline"
                >
                  {item.toModule}
                </button>
                {item.apiConfigs.map((cfg) => (
                  <Badge key={cfg} variant="declared">
                    {cfg}
                  </Badge>
                ))}
              </div>
              <div className="text-(--text-muted)">
                {t("diagnostics.apiConsumers", {
                  consumers: item.downstreamTransitiveConsumers.length,
                  edges: item.transitiveTaskEdgeCount
                })}
              </div>
            </div>

            <div className="flex shrink-0 items-center gap-1">
              <Button
                variant="ghost"
                onClick={() =>
                  inspect({
                    runId,
                    kind: "module-edge",
                    fromModule: item.fromModule,
                    toModule: item.toModule
                  })
                }
              >
                {t("diagnostics.inspectAction")}
              </Button>
              <Button
                variant="ghost"
                size="icon"
                title={t("inspector.locateOnCanvas")}
                onClick={() =>
                  locate({
                    runId,
                    kind: "module-edge",
                    fromModule: item.fromModule,
                    toModule: item.toModule
                  })
                }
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
