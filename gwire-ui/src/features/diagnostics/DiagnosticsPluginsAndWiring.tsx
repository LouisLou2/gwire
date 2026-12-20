import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { Boxes, CheckCircle2, GitBranch } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { VirtualList, type VirtualSortOption } from "@/components/ui/virtual-list";
import { Section } from "@/components/data/DataPrimitives";
import { useTabsStore } from "@/store/tabsStore";
import {
  WIRING_ORIGINS,
  type HealthReport,
  type PluginFootprintEntry
} from "@/types";

type PluginSort = "modules" | "tasks" | "name";

export function DynamicPluginFootprintSection({
  runId,
  health
}: {
  runId: string;
  health: HealthReport;
}) {
  const { t } = useTranslation();
  const locate = useTabsStore((s) => s.locate);
  const [query, setQuery] = useState("");
  const [sortBy, setSortBy] = useState<PluginSort>("modules");

  const plugins: PluginFootprintEntry[] = health.pluginFootprint ?? [];
  const sortOptions: readonly VirtualSortOption<PluginSort>[] = useMemo(
    () => [
      { id: "modules", label: t("diagnostics.sortModules") },
      { id: "tasks", label: t("diagnostics.sortTasks") },
      { id: "name", label: t("diagnostics.sortName") }
    ],
    [t]
  );

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    const base = q
      ? plugins.filter(
          (p) =>
            p.displayName.toLowerCase().includes(q) ||
            p.pluginClass.toLowerCase().includes(q) ||
            p.owner.toLowerCase().includes(q) ||
            p.modules.some((m) => m.toLowerCase().includes(q))
        )
      : [...plugins];
    if (sortBy === "tasks") base.sort((a, b) => b.taskCount - a.taskCount);
    else if (sortBy === "name") base.sort((a, b) => a.displayName.localeCompare(b.displayName));
    else base.sort((a, b) => b.moduleCount - a.moduleCount || b.taskCount - a.taskCount);
    return base;
  }, [plugins, query, sortBy]);

  return (
    <Section
      title={t("diagnostics.pluginFootprintTitle", { count: plugins.length })}
      icon={<Boxes className="h-3.5 w-3.5" />}
    >
      <VirtualList
        items={filtered}
        getItemKey={(plugin) => plugin.pluginClass}
        estimateSize={88}
        dynamicHeight
        heightClass="h-[calc(100vh-14.5rem)] min-h-80"
        filterQuery={query}
        onFilterChange={setQuery}
        filterPlaceholder={t("common.filterPlaceholder")}
        countLabel={t("common.showingCount", { shown: filtered.length, total: plugins.length })}
        sortOptions={sortOptions}
        activeSort={sortBy}
        onSortChange={setSortBy}
        emptyText={query.trim() ? t("common.noMatches") : t("diagnostics.noneObserved")}
        renderItem={(plugin) => (
          <div className="space-y-1.5 px-3 py-2.5 text-xs">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex min-w-0 items-center gap-2">
                <span className="truncate font-mono-tabular font-semibold text-(--text-primary)">
                  {plugin.displayName}
                </span>
                <Badge>{plugin.owner}</Badge>
              </div>
              <span className="font-mono-tabular text-(--text-secondary)">
                {plugin.isCompilerPlugin
                  ? t("diagnostics.compilerPluginReach", { count: plugin.moduleCount })
                  : t("diagnostics.pluginModulesAndTasks", {
                      modules: plugin.moduleCount,
                      tasks: plugin.taskCount
                    })}
              </span>
            </div>

            {plugin.modules.length > 0 && (
              <div className="flex flex-wrap gap-1">
                {plugin.modules.map((mod) => (
                  <button
                    key={mod}
                    type="button"
                    onClick={() => locate({ runId, kind: "module", module: mod })}
                    className="cursor-pointer rounded border border-(--border) bg-(--bg-elevated) px-1.5 py-0.5 font-mono-tabular text-xs text-(--text-secondary) hover:border-(--border-strong) hover:text-(--text-primary)"
                  >
                    {mod}
                  </button>
                ))}
              </div>
            )}
          </div>
        )}
      />
    </Section>
  );
}

export function ExplicitWiringSection({
  runId,
  health
}: {
  runId: string;
  health: HealthReport;
}) {
  const { t } = useTranslation();
  const locate = useTabsStore((s) => s.locate);
  const [showToolWired, setShowToolWired] = useState(false);
  const [query, setQuery] = useState("");

  const summary = health.explicitDependsSummary;
  const entries = summary?.entries ?? [];
  const projectAndThirdParty = entries.filter((e) => e.origin !== WIRING_ORIGINS.TOOL_WIRED);
  const toolWiredEntries = entries.filter((e) => e.origin === WIRING_ORIGINS.TOOL_WIRED);

  const projectCount = summary?.projectAuthoredCount ?? 0;
  const thirdPartyCount = summary?.thirdPartyCount ?? 0;
  const toolWiredCount = summary?.toolWiredCount ?? toolWiredEntries.length;

  const activePool = showToolWired ? entries : projectAndThirdParty;
  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return activePool;
    return activePool.filter(
      (e) =>
        e.step.edge.from.toLowerCase().includes(q) ||
        e.step.edge.to.toLowerCase().includes(q) ||
        e.origin.toLowerCase().includes(q)
    );
  }, [activePool, query]);

  return (
    <Section
      title={t("diagnostics.explicitDependsTitle", { count: summary?.totalCount ?? entries.length })}
      icon={<GitBranch className="h-3.5 w-3.5" />}
      right={
        toolWiredEntries.length > 0 ? (
          <Button
            variant={showToolWired ? "primary" : "default"}
            onClick={() => setShowToolWired((v) => !v)}
          >
            {showToolWired
              ? t("diagnostics.hideToolWired")
              : t("diagnostics.showToolWired", { count: toolWiredEntries.length })}
          </Button>
        ) : undefined
      }
    >
      <div className="space-y-3 text-xs">
        <div className="flex flex-wrap items-center gap-2 rounded-md border border-(--border) bg-(--bg-surface) px-3 py-2">
          <Badge variant={projectCount === 0 ? "observed" : "inferred"}>
            {t("diagnostics.wiringProjectAuthored", { count: projectCount })}
          </Badge>
          <Badge variant="declared">
            {t("diagnostics.wiringThirdParty", { count: thirdPartyCount })}
          </Badge>
          <Badge>{t("diagnostics.wiringToolWired", { count: toolWiredCount })}</Badge>
        </div>

        {projectCount === 0 && (
          <div className="flex items-center gap-2 rounded-md border border-emerald-500/25 bg-emerald-500/10 px-3 py-2 text-emerald-800 dark:text-emerald-200">
            <CheckCircle2 className="h-4 w-4 shrink-0" />
            <span>{t("diagnostics.wiringCleanPass")}</span>
          </div>
        )}

        <VirtualList
          items={filtered}
          getItemKey={(e, idx) => `${idx}-${e.step.edge.from}-${e.step.edge.to}`}
          estimateSize={44}
          heightClass="h-[calc(100vh-19.5rem)] min-h-64"
          filterQuery={query}
          onFilterChange={setQuery}
          filterPlaceholder={t("common.filterPlaceholder")}
          countLabel={t("common.showingCount", { shown: filtered.length, total: activePool.length })}
          emptyText={query.trim() ? t("common.noMatches") : t("diagnostics.noneObserved")}
          renderItem={(entry) => (
            <button
              type="button"
              onClick={() =>
                locate({
                  runId,
                  kind: "task-edge",
                  from: entry.step.edge.from,
                  to: entry.step.edge.to,
                  edgeType: entry.step.edge.type
                })
              }
              className="flex w-full cursor-pointer items-center justify-between gap-2 px-3 py-2.5 text-left hover:bg-(--bg-elevated)"
            >
              <span className="gwire-mono-title text-xs">
                {entry.step.edge.from} → {entry.step.edge.to}
              </span>
              <Badge>{entry.origin}</Badge>
            </button>
          )}
        />
      </div>
    </Section>
  );
}
