import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Gauge, Layers, Link2, Loader2 } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { Section } from "@/components/data/DataPrimitives";
import { moduleOfTaskPath } from "@/lib/entityIds";
import { useRunsStore } from "@/store/runsStore";
import { useSurfaceStore } from "@/store/surfaceStore";
import { useTabsStore, type DocumentTabInstance } from "@/store/tabsStore";
import { RUN_CAPABILITIES } from "@/types";
import { BlastFootprintSection } from "./DiagnosticsBlastSection";
import { ApiExposureSection, ModuleCyclesSection } from "./DiagnosticsCoreSections";
import { DiagnosticsNav } from "./DiagnosticsNav";
import { DynamicPluginFootprintSection, ExplicitWiringSection } from "./DiagnosticsPluginsAndWiring";
import { CouplingHubsSection } from "./DiagnosticsTelemetryAndHubs";

export function DiagnosticsTab({ runId, tab }: { runId: string; tab: DocumentTabInstance }) {
  const { t } = useTranslation();
  const [refreshingOptIn, setRefreshingOptIn] = useState(false);

  const run = useRunsStore((s) => s.runsById[runId]);
  const health = useRunsStore((s) => s.healthByRunId[runId]);
  const reloadHealth = useRunsStore((s) => s.reloadHealth);
  const updateTabFilters = useTabsStore((s) => s.updateTabFilters);
  const locate = useTabsStore((s) => s.locate);
  const activeCategory = useSurfaceStore((s) => s.diagnosticsCategory);
  const setDiagnosticsCategory = useSurfaceStore((s) => s.setDiagnosticsCategory);

  const { includeAllScopes, includeLayerObservations, showLifecycleAnchorHubs } = tab.filters;

  useEffect(() => {
    const controller = new AbortController();
    setRefreshingOptIn(true);
    void reloadHealth(runId, { includeAllScopes, includeLayerObservations }, controller.signal).finally(
      () => {
        if (!controller.signal.aborted) setRefreshingOptIn(false);
      }
    );
    return () => controller.abort();
  }, [runId, includeAllScopes, includeLayerObservations, reloadHealth]);

  if (!run || !run.snapshot || !health) {
    return <div className="gwire-empty-center">{t("diagnostics.loading")}</div>;
  }

  const hiddenPairs = health.hiddenNonMainModulePairs ?? 0;
  const scopeEntries = Object.entries(health.hiddenScopeCounts ?? {});
  const hotspots = run.snapshot.hotspots;
  const hubCount = showLifecycleAnchorHubs
    ? hotspots.couplingHubs.length + (hotspots.lifecycleAnchorHubs?.length ?? 0)
    : hotspots.couplingHubs.length;
  const avoidance = run.capabilities[RUN_CAPABILITIES.CONFIG_AVOIDANCE]?.available
    ? health.configurationAvoidance
    : null;

  return (
    <div className="flex h-full min-h-0 flex-col bg-(--bg-canvas)">
      <div className="flex shrink-0 flex-wrap items-center justify-between gap-2 border-b border-(--border) bg-(--bg-elevated)/60 px-4 py-2 text-xs">
        <div className="flex flex-wrap items-center gap-2 font-mono-tabular text-(--text-secondary)">
          <span>
            {t("diagnostics.scopeSummary", {
              active: health.totalModules,
              repo: health.totalEvaluatedProjects ?? health.totalModules,
              tasks: health.totalTasks
            })}
          </span>
          {hiddenPairs > 0 && !includeAllScopes && (
            <Badge title={scopeEntries.map(([k, v]) => `${k}: ${v}`).join(", ")}>
              {t("canvas.hiddenNonMainBadge", { count: hiddenPairs })}
            </Badge>
          )}
          <Popover>
            <PopoverTrigger asChild>
              <button
                type="button"
                className="gwire-chip font-mono-tabular"
                title={t("diagnostics.longestChainNote")}
              >
                <Link2 className="h-3 w-3" />
                <span>{t("diagnostics.longestChainPill", { hops: hotspots.longestChain.hopCount })}</span>
              </button>
            </PopoverTrigger>
            <PopoverContent align="start" className="w-96 space-y-2 p-3 text-xs">
              <div className="font-semibold text-(--text-primary)">
                {t("diagnostics.longestChainTitle", { hops: hotspots.longestChain.hopCount })}
              </div>
              <p className="text-(--text-muted)">{t("diagnostics.longestChainNote")}</p>
              <div className="max-h-56 divide-y divide-(--border) overflow-y-auto rounded border border-(--border)">
                {hotspots.longestChain.tasks.map((task, idx) => (
                  <button
                    key={`${idx}-${task}`}
                    type="button"
                    onClick={() => locate({ runId, kind: "task", taskPath: task, module: moduleOfTaskPath(task) })}
                    className="flex w-full cursor-pointer items-center gap-2 px-2.5 py-1.5 text-left hover:bg-(--bg-elevated)"
                  >
                    <span className="w-6 shrink-0 font-mono-tabular text-(--text-muted)">#{idx + 1}</span>
                    <span className="gwire-mono-title">{task}</span>
                  </button>
                ))}
              </div>
            </PopoverContent>
          </Popover>
          {avoidance && (
            <Badge title={t("diagnostics.configAvoidanceTitle")}>
              <Gauge className="mr-1 h-3 w-3" />
              {t("diagnostics.caSummaryPill", {
                reg: avoidance.registeredTasks,
                extra: avoidance.extraDuringGraphCalc
              })}
            </Badge>
          )}
          {refreshingOptIn && <Loader2 className="h-3.5 w-3.5 animate-spin text-(--text-muted)" />}
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          <Button
            variant={includeAllScopes ? "primary" : "default"}
            onClick={() => updateTabFilters(runId, tab.id, { includeAllScopes: !includeAllScopes })}
          >
            {t("diagnostics.toggleAllScopes")}
          </Button>
          <Button
            variant={includeLayerObservations ? "primary" : "default"}
            onClick={() =>
              updateTabFilters(runId, tab.id, {
                includeLayerObservations: !includeLayerObservations
              })
            }
          >
            {t("diagnostics.toggleLayerObservations")}
          </Button>
        </div>
      </div>

      <div className="flex min-h-0 flex-1 overflow-hidden">
        <DiagnosticsNav
          activeCategory={activeCategory}
          onSelect={setDiagnosticsCategory}
          counts={{
            cycles: health.moduleCycles?.length ?? 0,
            "api-exposure": health.apiExposures.length,
            "blast-footprint": health.blastRadiusFootprint.length,
            plugins: health.pluginFootprint?.length ?? 0,
            "explicit-wiring": health.explicitDependsSummary?.totalCount ?? 0,
            "coupling-hubs": hubCount
          }}
        />

        <div className="min-w-0 flex-1 overflow-y-auto p-5">
          <div className="mx-auto max-w-5xl space-y-5">
            {activeCategory === "cycles" && (
              <ModuleCyclesSection
                runId={runId}
                health={health}
                couplings={run.snapshot.modules.couplings}
                moduleEdges={run.snapshot.snapshot.moduleEdges}
              />
            )}
            {activeCategory === "api-exposure" && <ApiExposureSection runId={runId} health={health} />}
            {activeCategory === "blast-footprint" && <BlastFootprintSection runId={runId} health={health} />}
            {activeCategory === "plugins" && <DynamicPluginFootprintSection runId={runId} health={health} />}
            {activeCategory === "explicit-wiring" && <ExplicitWiringSection runId={runId} health={health} />}
            {activeCategory === "coupling-hubs" && (
              <CouplingHubsSection
                runId={runId}
                hotspots={hotspots}
                showAnchors={showLifecycleAnchorHubs}
                onToggleAnchors={() =>
                  updateTabFilters(runId, tab.id, {
                    showLifecycleAnchorHubs: !showLifecycleAnchorHubs
                  })
                }
              />
            )}

            {includeLayerObservations && (
              <Section
                title={t("diagnostics.layerObservationsTitle", {
                  count: health.layerObservations.length
                })}
                icon={<Layers className="h-3.5 w-3.5" />}
              >
                {health.layerObservations.length === 0 ? (
                  <div className="rounded-md border border-(--border) bg-(--bg-surface) px-3 py-2 text-xs text-(--text-muted)">
                    {t("diagnostics.noneObserved")}
                  </div>
                ) : (
                  <div className="gwire-list-card">
                    {health.layerObservations.map((obs) => (
                      <button
                        key={`${obs.kind}-${obs.fromModule}-${obs.toModule}`}
                        type="button"
                        onClick={() =>
                          locate({
                            runId,
                            kind: "module-edge",
                            fromModule: obs.fromModule,
                            toModule: obs.toModule
                          })
                        }
                        className="flex w-full cursor-pointer items-center justify-between gap-2 px-3 py-2 text-left text-xs hover:bg-(--bg-elevated)"
                      >
                        <span className="font-mono-tabular text-(--text-primary)">
                          {obs.fromModule} → {obs.toModule}
                        </span>
                        <Badge>{obs.kind}</Badge>
                      </button>
                    ))}
                  </div>
                )}
              </Section>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
