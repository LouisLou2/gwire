import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { AlertTriangle, CheckCircle2, Clock, Info } from "lucide-react";
import { EmptyState, Section, StatBox } from "@/components/data/DataPrimitives";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { VirtualList } from "@/components/ui/virtual-list";
import { moduleOfTaskPath } from "@/lib/entityIds";
import { formatDurationMs } from "@/lib/utils";
import { useSurfaceStore } from "@/store/surfaceStore";
import { useTabsStore } from "@/store/tabsStore";
import { useTraceStore } from "@/store/traceStore";
import { LIVE_RUN_VIEWS, TRACE_JOIN_STATUSES } from "@/types";
import { ReasonGroupsAndCompiles } from "./ReasonGroupsAndCompiles";
import { RootCausesSection } from "./RootCausesSection";

export function CacheDoctorTab({
  runId,
  activeTraceId
}: {
  runId: string;
  activeTraceId: string;
}) {
  const { t } = useTranslation();

  const trace = useTraceStore((s) => s.tracesById[activeTraceId]);
  const report = useTraceStore((s) => s.cacheDoctorById[activeTraceId]);
  const loading = useTraceStore((s) => Boolean(s.loadingByKey[`bundle:${activeTraceId}`]));
  const error = useTraceStore((s) => s.errorByKey[`bundle:${activeTraceId}`] ?? null);

  const openLiveRunView = useSurfaceStore((s) => s.openLiveRunView);
  const inspect = useTabsStore((s) => s.inspect);

  const [unattrQuery, setUnattrQuery] = useState("");

  const filteredUnattr = useMemo(() => {
    const items = report?.unattributedExecuted ?? [];
    const q = unattrQuery.trim().toLowerCase();
    if (!q) return items;
    return items.filter((u) => u.taskPath.toLowerCase().includes(q) || u.outcome.toLowerCase().includes(q));
  }, [report?.unattributedExecuted, unattrQuery]);

  if (loading && !report) {
    return <div className="gwire-empty-center">{t("trace.loading")}</div>;
  }

  if (error && !report) {
    return (
      <div className="p-6">
        <EmptyState tone="error" icon={<AlertTriangle className="h-5 w-5" />} description={error} />
      </div>
    );
  }

  if (!report) return null;

  const inspectTask = (taskPath: string, modPath?: string) => {
    inspect({
      runId,
      kind: "task",
      taskPath,
      module: modPath || moduleOfTaskPath(taskPath)
    });
  };

  const locateInTimeline = (taskPath: string) => {
    openLiveRunView(runId, LIVE_RUN_VIEWS.TIMELINE, { traceId: activeTraceId, focusTaskPath: taskPath });
  };

  return (
    <div className="h-full overflow-y-auto bg-(--bg-canvas) p-4 text-xs">
      <div className="mx-auto max-w-6xl space-y-5">
        {!report.succeeded && (
          <EmptyState
            tone="error"
            icon={<AlertTriangle className="h-4 w-4" />}
            title={t("trace.failedBuildTitle")}
            description={trace?.metadata.failureSummary ?? t("trace.statusFailed")}
          />
        )}

        {report.joinStatus !== TRACE_JOIN_STATUSES.AVAILABLE && (
          <EmptyState
            icon={<Info className="h-4 w-4" />}
            title={t("trace.joinStatusTitle", { status: report.joinStatus })}
            description={
              report.joinStatus === TRACE_JOIN_STATUSES.UNAVAILABLE
                ? t("trace.unjoinedNotice")
                : t("trace.partialJoinNotice", {
                    count: (report.unmatchedTraceTasks ?? report.unmatchedExecutedTasks).length
                  })
            }
          />
        )}

        <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-3 lg:grid-cols-6">
          <StatBox label={t("trace.executedCount")} value={report.executedCount} />
          <StatBox label={t("trace.fromCacheCount")} value={report.fromCacheCount} />
          <StatBox label={t("trace.upToDateCount")} value={report.upToDateCount} />
          <StatBox label={t("trace.failedCount")} value={report.failedCount} />
          <StatBox label={t("trace.rootCount")} value={report.rootCauses.length} />
          <StatBox
            label={t("trace.nonIncrementalCount")}
            value={report.nonIncrementalCompiles.length}
          />
        </div>

        {report.executedCount === 0 && report.failedCount === 0 ? (
          <EmptyState
            tone="success"
            icon={<CheckCircle2 className="h-4 w-4" />}
            title={t("trace.zeroMissesTitle")}
            description={t("trace.zeroMissesDesc")}
          />
        ) : (
          <RootCausesSection
            report={report}
            onLocateInTimeline={locateInTimeline}
            onInspectTask={inspectTask}
          />
        )}

        {report.unattributedExecuted.length > 0 && (
          <Section
            title={t("trace.unattributedTitle", { count: report.unattributedExecuted.length })}
            icon={<Info className="h-3.5 w-3.5 text-(--text-muted)" />}
          >
            <VirtualList
              items={filteredUnattr}
              getItemKey={(u) => u.taskPath}
              estimateSize={42}
              heightClass="h-[min(40vh,320px)]"
              filterQuery={unattrQuery}
              onFilterChange={setUnattrQuery}
              filterPlaceholder={t("common.filterPlaceholder")}
              countLabel={t("common.showingCount", {
                shown: filteredUnattr.length,
                total: report.unattributedExecuted.length
              })}
              emptyText={t("common.noMatches")}
              renderItem={(u) => (
                <div className="gwire-list-row-wrap py-2">
                  <div className="flex min-w-0 flex-1 items-center gap-1.5">
                    <Badge>{u.outcome}</Badge>
                    <span className="gwire-mono-title text-xs">{u.taskPath}</span>
                  </div>
                  <div className="flex shrink-0 items-center gap-1.5">
                    <span className="font-mono-tabular text-(--text-secondary)">
                      {formatDurationMs(u.durationMs)}
                    </span>
                    <Button variant="ghost" onClick={() => locateInTimeline(u.taskPath)}>
                      <Clock className="h-3 w-3" />
                    </Button>
                  </div>
                </div>
              )}
            />
          </Section>
        )}

        <ReasonGroupsAndCompiles
          report={report}
          onLocateInTimeline={locateInTimeline}
          onInspectTask={inspectTask}
        />
      </div>
    </div>
  );
}
