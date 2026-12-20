import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { Clock, Cpu, Layers, Search } from "lucide-react";
import { Section } from "@/components/data/DataPrimitives";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { VirtualList } from "@/components/ui/virtual-list";
import { formatDurationMs } from "@/lib/utils";
import type { CacheDoctorReport } from "@/types";

export function ReasonGroupsAndCompiles({
  report,
  onLocateInTimeline,
  onInspectTask
}: {
  report: CacheDoctorReport;
  onLocateInTimeline: (taskPath: string) => void;
  onInspectTask: (taskPath: string, modulePath: string) => void;
}) {
  const { t } = useTranslation();
  const [reasonQuery, setReasonQuery] = useState("");
  const [compileQuery, setCompileQuery] = useState("");

  const filteredReasons = useMemo(() => {
    const q = reasonQuery.trim().toLowerCase();
    if (!q) return report.reasonGroups;
    return report.reasonGroups.filter(
      (g) =>
        g.propertyKey.toLowerCase().includes(q) ||
        g.kind.toLowerCase().includes(q) ||
        g.sampleDetail.toLowerCase().includes(q)
    );
  }, [report.reasonGroups, reasonQuery]);

  const filteredCompiles = useMemo(() => {
    const q = compileQuery.trim().toLowerCase();
    if (!q) return report.nonIncrementalCompiles;
    return report.nonIncrementalCompiles.filter(
      (c) => c.taskPath.toLowerCase().includes(q) || c.classification.toLowerCase().includes(q)
    );
  }, [report.nonIncrementalCompiles, compileQuery]);

  return (
    <div className="grid gap-4 lg:grid-cols-2">
      <Section
        title={t("trace.reasonGroupsTitle", { count: report.reasonGroups.length })}
        icon={<Layers className="h-3.5 w-3.5 text-(--text-muted)" />}
      >
        <VirtualList
          items={filteredReasons}
          getItemKey={(g) => `${g.kind}:${g.propertyKey}`}
          estimateSize={58}
          heightClass="h-[min(45vh,380px)]"
          filterQuery={reasonQuery}
          onFilterChange={setReasonQuery}
          filterPlaceholder={t("common.filterPlaceholder")}
          countLabel={t("common.showingCount", {
            shown: filteredReasons.length,
            total: report.reasonGroups.length
          })}
          emptyText={reasonQuery.trim() ? t("common.noMatches") : t("trace.noReasonGroups")}
          renderItem={(g) => (
            <div className="space-y-1 px-3 py-2 text-xs">
              <div className="flex items-center justify-between gap-2">
                <div className="flex min-w-0 items-center gap-1.5">
                  <Badge>{g.kind}</Badge>
                  <span className="truncate font-mono-tabular font-medium text-(--text-primary)">
                    {g.propertyKey}
                  </span>
                </div>
                <span className="shrink-0 font-mono-tabular text-(--text-secondary)">
                  {g.taskCount}t · {formatDurationMs(g.totalWorkMs)}
                </span>
              </div>
              <div className="truncate font-mono-tabular text-xs text-(--text-muted)">
                {g.sampleDetail}
              </div>
            </div>
          )}
        />
      </Section>

      <Section
        title={t("trace.nonIncrementalTitle", { count: report.nonIncrementalCompiles.length })}
        icon={<Cpu className="h-3.5 w-3.5 text-(--text-muted)" />}
      >
        <VirtualList
          items={filteredCompiles}
          getItemKey={(c) => c.taskPath}
          estimateSize={44}
          heightClass="h-[min(45vh,380px)]"
          filterQuery={compileQuery}
          onFilterChange={setCompileQuery}
          filterPlaceholder={t("common.filterPlaceholder")}
          countLabel={t("common.showingCount", {
            shown: filteredCompiles.length,
            total: report.nonIncrementalCompiles.length
          })}
          emptyText={compileQuery.trim() ? t("common.noMatches") : t("trace.noNonIncremental")}
          renderItem={(c) => (
            <div className="gwire-list-row-wrap py-2">
              <div className="flex min-w-0 flex-1 items-center gap-1.5">
                <Badge>{c.classification}</Badge>
                <span className="gwire-mono-title text-xs">{c.taskPath}</span>
              </div>
              <div className="flex shrink-0 items-center gap-1.5">
                <span className="font-mono-tabular text-(--text-secondary)">
                  {formatDurationMs(c.durationMs)}
                </span>
                <Button variant="ghost" onClick={() => onLocateInTimeline(c.taskPath)}>
                  <Clock className="h-3 w-3" />
                </Button>
                <Button variant="ghost" onClick={() => onInspectTask(c.taskPath, c.modulePath)}>
                  <Search className="h-3 w-3" />
                </Button>
              </div>
            </div>
          )}
        />
      </Section>
    </div>
  );
}
