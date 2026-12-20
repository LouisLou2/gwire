import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { AlertCircle, Info } from "lucide-react";
import { Section } from "@/components/data/DataPrimitives";
import { VirtualList, type VirtualSortOption } from "@/components/ui/virtual-list";
import { formatDurationMs } from "@/lib/utils";
import { usePrefsStore } from "@/store/prefsStore";
import type { CacheDoctorReport } from "@/types";
import { RootCauseRow } from "./RootCauseRow";

type RootSortKey = "cascadingWorkMs" | "selfDurationMs" | "downstreamTaskCount";

export function RootCausesSection({
  report,
  onLocateInTimeline,
  onInspectTask
}: {
  report: CacheDoctorReport;
  onLocateInTimeline: (taskPath: string) => void;
  onInspectTask: (taskPath: string, modulePath: string) => void;
}) {
  const { t } = useTranslation();
  const ideScheme = usePrefsStore((s) => s.prefs.ideScheme ?? "idea");
  const [sortBy, setSortBy] = useState<RootSortKey>("cascadingWorkMs");
  const [query, setQuery] = useState("");

  const sortOptions: readonly VirtualSortOption<RootSortKey>[] = useMemo(
    () => [
      { id: "cascadingWorkMs", label: t("trace.sortCascadingWork") },
      { id: "selfDurationMs", label: t("trace.sortSelfTime") },
      { id: "downstreamTaskCount", label: t("trace.sortDownstream") }
    ],
    [t]
  );

  const filteredSortedRoots = useMemo(() => {
    const q = query.trim().toLowerCase();
    const base = q
      ? report.rootCauses.filter(
          (r) =>
            r.taskPath.toLowerCase().includes(q) ||
            r.primaryReasonKey.toLowerCase().includes(q) ||
            r.primaryReasonKind.toLowerCase().includes(q)
        )
      : [...report.rootCauses];
    base.sort((a, b) => b[sortBy] - a[sortBy] || a.taskPath.localeCompare(b.taskPath));
    return base;
  }, [report.rootCauses, sortBy, query]);

  return (
    <Section
      title={t("trace.rootCausesTitle", { count: report.rootCauses.length })}
      icon={<AlertCircle className="h-3.5 w-3.5 text-amber-500" />}
    >
      <div className="space-y-2.5">
        {report.sharedDownstreamTasks > 0 && (
          <div className="flex items-start gap-2 rounded-md border border-(--border) bg-(--bg-elevated)/60 px-3 py-2 text-xs text-(--text-secondary)">
            <Info className="mt-0.5 h-3.5 w-3.5 shrink-0 text-(--text-muted)" />
            <span>
              {t("trace.sharedDownstreamNote", {
                shared: report.sharedDownstreamTasks,
                totalWork: formatDurationMs(report.totalExecutedWorkMs)
              })}
            </span>
          </div>
        )}

        <VirtualList
          items={filteredSortedRoots}
          getItemKey={(root) => root.taskPath}
          estimateSize={132}
          dynamicHeight
          heightClass="h-[min(60vh,560px)]"
          filterQuery={query}
          onFilterChange={setQuery}
          filterPlaceholder={t("common.filterPlaceholder")}
          countLabel={t("common.showingCount", {
            shown: filteredSortedRoots.length,
            total: report.rootCauses.length
          })}
          sortOptions={sortOptions}
          activeSort={sortBy}
          onSortChange={setSortBy}
          emptyText={query.trim() ? t("common.noMatches") : t("trace.noRootCauses")}
          renderItem={(root) => (
            <RootCauseRow
              root={root}
              ideScheme={ideScheme}
              onLocateInTimeline={onLocateInTimeline}
              onInspectTask={onInspectTask}
            />
          )}
        />
      </div>
    </Section>
  );
}
