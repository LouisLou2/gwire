import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Clock } from "lucide-react";
import { CollapsibleList, Section, StatRow } from "@/components/data/DataPrimitives";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { formatDurationMs } from "@/lib/utils";
import { useRunsStore } from "@/store/runsStore";
import { useSurfaceStore } from "@/store/surfaceStore";
import { useTraceStore } from "@/store/traceStore";
import { LIVE_RUN_VIEWS } from "@/types";

export function TaskLiveSpanSection({ runId, taskPath }: { runId: string; taskPath: string }) {
  const { t } = useTranslation();
  const [reasonsExpanded, setReasonsExpanded] = useState(false);

  const activeTraceId = useRunsStore((s) => s.runsById[runId]?.traces[0]?.traceId ?? null);
  const trace = useTraceStore((s) => (activeTraceId ? s.tracesById[activeTraceId] : undefined));
  const openLiveRunView = useSurfaceStore((s) => s.openLiveRunView);

  if (!activeTraceId || !trace) return null;
  const span = trace.tasks.find((s) => s.taskPath === taskPath);
  if (!span) return null;

  return (
    <Section
      title={t("trace.liveSpanSection")}
      icon={<Clock className="h-3.5 w-3.5 text-(--text-muted)" />}
      right={
        <Button
          variant="ghost"
          onClick={() =>
            openLiveRunView(runId, LIVE_RUN_VIEWS.TIMELINE, {
              traceId: activeTraceId,
              focusTaskPath: taskPath
            })
          }
        >
          <Clock className="h-3 w-3" />
          <span>{t("trace.locateInTimeline")}</span>
        </Button>
      }
    >
      <div className="space-y-2 rounded-md border border-(--border) bg-(--bg-canvas) p-3 text-xs">
        <StatRow
          label={t("trace.outcomeLabel")}
          value={<Badge>{span.outcome}</Badge>}
        />
        <StatRow
          label={t("trace.durationLabel")}
          value={formatDurationMs(span.durationMs)}
        />
        <StatRow
          label={t("trace.incrementalLabel")}
          value={span.isIncremental ? t("trace.incremental") : t("trace.nonIncremental")}
        />

        {span.executionReasons.length > 0 && (
          <div className="pt-1">
            <CollapsibleList
              items={span.executionReasons}
              defaultCount={3}
              expanded={reasonsExpanded}
              onToggle={() => setReasonsExpanded((v) => !v)}
              renderItem={(reason, idx) => (
                <div key={idx} className="px-2.5 py-1.5 font-mono-tabular text-xs text-(--text-secondary)">
                  {reason}
                </div>
              )}
            />
          </div>
        )}
      </div>
    </Section>
  );
}
