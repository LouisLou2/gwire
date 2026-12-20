import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { Anchor, Network } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { VirtualList, type VirtualSortOption } from "@/components/ui/virtual-list";
import { Section } from "@/components/data/DataPrimitives";
import { useTabsStore } from "@/store/tabsStore";
import type { HotspotsReport } from "@/types";

type HubSort = "fanIn" | "crossModule" | "name";

export function CouplingHubsSection({
  runId,
  hotspots,
  showAnchors,
  onToggleAnchors
}: {
  runId: string;
  hotspots: HotspotsReport;
  showAnchors: boolean;
  onToggleAnchors: () => void;
}) {
  const { t } = useTranslation();
  const locate = useTabsStore((s) => s.locate);
  const [query, setQuery] = useState("");
  const [sortBy, setSortBy] = useState<HubSort>("fanIn");

  const hiddenAnchors = hotspots.hiddenLifecycleAnchorHubs ?? 0;
  const baseHubs = useMemo(
    () =>
      showAnchors
        ? [...hotspots.couplingHubs, ...(hotspots.lifecycleAnchorHubs ?? [])]
        : hotspots.couplingHubs,
    [showAnchors, hotspots.couplingHubs, hotspots.lifecycleAnchorHubs]
  );

  const sortOptions: readonly VirtualSortOption<HubSort>[] = useMemo(
    () => [
      { id: "fanIn", label: t("diagnostics.sortFanIn") },
      { id: "crossModule", label: t("diagnostics.sortCrossMod") },
      { id: "name", label: t("diagnostics.sortName") }
    ],
    [t]
  );

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    const copy = q
      ? baseHubs.filter(
          (h) => h.taskPath.toLowerCase().includes(q) || h.module.toLowerCase().includes(q)
        )
      : [...baseHubs];
    if (sortBy === "crossModule") {
      copy.sort((a, b) => b.crossModuleFanIn - a.crossModuleFanIn || b.fanIn - a.fanIn);
    } else if (sortBy === "name") {
      copy.sort((a, b) => a.taskPath.localeCompare(b.taskPath));
    } else {
      copy.sort((a, b) => b.fanIn - a.fanIn || a.taskPath.localeCompare(b.taskPath));
    }
    return copy;
  }, [baseHubs, query, sortBy]);

  return (
    <Section
      title={t("diagnostics.couplingHubsTitle", { count: baseHubs.length })}
      icon={<Network className="h-3.5 w-3.5" />}
      right={
        hiddenAnchors > 0 ? (
          <Button variant={showAnchors ? "primary" : "default"} onClick={onToggleAnchors}>
            <Anchor className="h-3.5 w-3.5" />
            {showAnchors
              ? t("diagnostics.hideAnchorHubs")
              : t("diagnostics.showAnchorHubs", { count: hiddenAnchors })}
          </Button>
        ) : undefined
      }
    >
      <VirtualList
        items={filtered}
        getItemKey={(hub) => hub.taskPath}
        estimateSize={56}
        heightClass="h-[calc(100vh-14.5rem)] min-h-80"
        filterQuery={query}
        onFilterChange={setQuery}
        filterPlaceholder={t("common.filterPlaceholder")}
        countLabel={t("common.showingCount", { shown: filtered.length, total: baseHubs.length })}
        sortOptions={sortOptions}
        activeSort={sortBy}
        onSortChange={setSortBy}
        emptyText={query.trim() ? t("common.noMatches") : t("diagnostics.noneObserved")}
        renderItem={(hub) => (
          <button
            type="button"
            onClick={() =>
              locate({ runId, kind: "task", taskPath: hub.taskPath, module: hub.module })
            }
            className="flex w-full cursor-pointer items-center justify-between gap-2 px-3 py-2 text-left text-xs hover:bg-(--bg-elevated)"
          >
            <div className="min-w-0">
              <div className="truncate font-mono-tabular font-medium text-(--text-primary)">
                {hub.taskPath}
              </div>
              <div className="gwire-mono-muted">{hub.module}</div>
            </div>
            <div className="flex shrink-0 items-center gap-2 font-mono-tabular text-(--text-secondary)">
              <Badge>Fan-In {hub.fanIn}</Badge>
              <Badge>Cross-Module {hub.crossModuleFanIn}</Badge>
            </div>
          </button>
        )}
      />
    </Section>
  );
}
