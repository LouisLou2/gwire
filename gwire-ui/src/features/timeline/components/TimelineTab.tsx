import { useEffect, useMemo, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { AlertTriangle } from "lucide-react";
import { EmptyState } from "@/components/data/DataPrimitives";
import { moduleOfTaskPath } from "@/lib/entityIds";
import { useSurfaceStore } from "@/store/surfaceStore";
import { useTabsStore } from "@/store/tabsStore";
import { useTraceStore } from "@/store/traceStore";
import { TRACE_JOIN_STATUSES } from "@/types";
import { packTimelineLanes, type TimelineItem } from "../engine/lanePacker";
import { TimelineCanvas, type TimelineCanvasHandle } from "./TimelineCanvas";
import { TimelineToolbar } from "./TimelineToolbar";

export function TimelineTab({
  runId,
  activeTraceId
}: {
  runId: string;
  activeTraceId: string;
}) {
  const { t } = useTranslation();
  const canvasRef = useRef<TimelineCanvasHandle>(null);

  const trace = useTraceStore((s) => s.tracesById[activeTraceId]);
  const criticalPath = useTraceStore((s) => s.criticalPathById[activeTraceId]);
  const loading = useTraceStore((s) => Boolean(s.loadingByKey[`bundle:${activeTraceId}`]));
  const error = useTraceStore((s) => s.errorByKey[`bundle:${activeTraceId}`] ?? null);

  const timelineFocusRequest = useSurfaceStore((s) => s.timelineFocusRequest);
  const selectedRef = useTabsStore((s) => {
    const ws = s.byRunId[runId];
    return ws ? ws.tabs[ws.activeTabId]?.selectedRef ?? null : null;
  });
  const inspect = useTabsStore((s) => s.inspect);

  const [groupByModule, setGroupByModule] = useState(false);
  const [hideUpToDate, setHideUpToDate] = useState(false);
  const [showTransforms, setShowTransforms] = useState(false);
  const [highlightCriticalPath, setHighlightCriticalPath] = useState(true);

  const layout = useMemo(() => {
    if (!trace) return null;
    return packTimelineLanes(trace, criticalPath, {
      groupByModule,
      hideUpToDate,
      showTransforms
    });
  }, [trace, criticalPath, groupByModule, hideUpToDate, showTransforms]);

  useEffect(() => {
    if (timelineFocusRequest?.taskPath && layout) {
      canvasRef.current?.focusTask(timelineFocusRequest.taskPath);
    }
  }, [timelineFocusRequest?.nonce, timelineFocusRequest?.taskPath, layout]);

  if (loading && !trace) {
    return <div className="gwire-empty-center">{t("trace.loading")}</div>;
  }

  if (error && !trace) {
    return (
      <div className="p-6">
        <EmptyState tone="error" icon={<AlertTriangle className="h-5 w-5" />} description={error} />
      </div>
    );
  }

  if (!trace || !layout) return null;

  const selectedTaskPath = selectedRef?.kind === "task" ? selectedRef.taskPath : null;

  const handleSelectItem = (item: TimelineItem | null) => {
    if (!item || item.kind !== "task") return;
    inspect({
      runId,
      kind: "task",
      taskPath: item.taskPath,
      module: item.modulePath || moduleOfTaskPath(item.taskPath)
    });
  };

  return (
    <div className="flex h-full min-h-0 flex-col bg-(--bg-canvas)">
      <TimelineToolbar
        groupByModule={groupByModule}
        onToggleGroupByModule={() => setGroupByModule((v) => !v)}
        hideUpToDate={hideUpToDate}
        onToggleHideUpToDate={() => setHideUpToDate((v) => !v)}
        showTransforms={showTransforms}
        onToggleTransforms={() => setShowTransforms((v) => !v)}
        highlightCriticalPath={highlightCriticalPath}
        onToggleCriticalPath={() => setHighlightCriticalPath((v) => !v)}
        criticalPath={criticalPath}
        onResetZoom={() => canvasRef.current?.resetZoom()}
      />

      {!trace.metadata.succeeded && (
        <div className="flex items-center gap-2 border-b border-rose-500/35 bg-rose-500/10 px-3 py-1.5 text-xs text-rose-700 dark:text-rose-300">
          <AlertTriangle className="h-3.5 w-3.5 shrink-0" />
          <span className="truncate font-mono-tabular">
            {t("trace.failedBuildBanner", {
              summary: trace.metadata.failureSummary ?? t("trace.statusFailed")
            })}
          </span>
        </div>
      )}

      {criticalPath && criticalPath.status !== TRACE_JOIN_STATUSES.AVAILABLE && (
        <div className="flex items-center gap-2 border-b border-(--border) bg-(--bg-surface) px-3 py-1 text-xs text-(--text-muted)">
          <span>
            {criticalPath.status === TRACE_JOIN_STATUSES.PARTIAL_JOIN
              ? t("trace.partialJoinNotice", { count: criticalPath.unmatchedTraceTasks.length })
              : t("trace.criticalPathUnavailableTooltip")}
          </span>
        </div>
      )}

      <div className="min-h-0 flex-1">
        <TimelineCanvas
          ref={canvasRef}
          layout={layout}
          selectedTaskPath={selectedTaskPath}
          highlightCriticalPath={highlightCriticalPath}
          criticalNodes={criticalPath?.nodes ?? []}
          onSelectItem={handleSelectItem}
        />
      </div>
    </div>
  );
}
