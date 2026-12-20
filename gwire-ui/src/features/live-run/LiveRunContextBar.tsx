import { useTranslation } from "react-i18next";
import { Clock, DatabaseZap } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { TracePickerSelect } from "@/features/cache-doctor/TracePickerSelect";
import { formatDurationMs } from "@/lib/utils";
import {
  LIVE_RUN_VIEWS,
  TRACE_JOIN_STATUSES,
  type BuildTraceRef,
  type CacheDoctorReport,
  type ExecutionTrace,
  type LiveRunView,
  type RuntimeCriticalPathReport
} from "@/types";

interface LiveRunContextBarProps {
  traces: BuildTraceRef[];
  activeTraceId: string;
  onSelectTrace: (traceId: string) => void;
  trace: ExecutionTrace | undefined;
  criticalPath: RuntimeCriticalPathReport | undefined;
  cacheDoctor: CacheDoctorReport | undefined;
  activeView: LiveRunView;
  onSelectView: (view: LiveRunView) => void;
}

export function LiveRunContextBar({
  traces,
  activeTraceId,
  onSelectTrace,
  trace,
  criticalPath,
  cacheDoctor,
  activeView,
  onSelectView
}: LiveRunContextBarProps) {
  const { t } = useTranslation();

  const activeRef = traces.find((tr) => tr.traceId === activeTraceId) ?? traces[0];
  const joinStatus = cacheDoctor?.joinStatus ?? criticalPath?.status ?? null;
  const unmatchedCount =
    criticalPath?.unmatchedTraceTasks.length ??
    cacheDoctor?.unmatchedTraceTasks?.length ??
    cacheDoctor?.unmatchedExecutedTasks.length ??
    0;
  const linkedSnapshot = trace?.metadata.snapshotId
    ? `@${trace.metadata.snapshotId.slice(0, 8)}`
    : null;
  const ccOutcome = trace?.metadata.configurationCache ?? activeRef?.configurationCache;
  const wallClockMs = trace?.metadata.wallClockMs ?? activeRef?.wallClockMs ?? 0;
  const succeeded = trace?.metadata.succeeded ?? activeRef?.succeeded ?? true;

  return (
    <div className="shrink-0 border-b border-(--border) bg-(--bg-surface)">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-(--border)/70 bg-(--bg-elevated)/60 px-3 py-1.5 text-xs">
        <div className="flex min-w-0 flex-wrap items-center gap-2">
          <TracePickerSelect
            traces={traces}
            selectedTraceId={activeTraceId}
            onSelectTrace={onSelectTrace}
          />
          <span className="font-mono-tabular text-(--text-secondary)">
            {formatDurationMs(wallClockMs)}
          </span>
          {ccOutcome && (
            <Badge variant={ccOutcome === "HIT" ? "observed" : "default"}>
              CC: {ccOutcome}
            </Badge>
          )}
          <Badge variant={succeeded ? "observed" : "inferred"}>
            {succeeded ? t("trace.statusOk") : t("trace.statusFailed")}
          </Badge>
          {linkedSnapshot && (
            <span
              className="font-mono-tabular text-xs text-(--text-muted)"
              title={trace?.metadata.snapshotId ?? undefined}
            >
              {t("liveRun.linkedSnapshot", { sha: linkedSnapshot })}
            </span>
          )}
          {joinStatus && (
            <Badge
              variant={
                joinStatus === TRACE_JOIN_STATUSES.AVAILABLE
                  ? "observed"
                  : joinStatus === TRACE_JOIN_STATUSES.PARTIAL_JOIN
                    ? "declared"
                    : "default"
              }
            >
              {joinStatus === TRACE_JOIN_STATUSES.PARTIAL_JOIN && unmatchedCount > 0
                ? t("liveRun.joinPartialBadge", { status: joinStatus, count: unmatchedCount })
                : joinStatus}
            </Badge>
          )}
        </div>
      </div>

      <div className="flex items-center gap-1 px-3 py-1.5">
        <button
          type="button"
          onClick={() => onSelectView(LIVE_RUN_VIEWS.TIMELINE)}
          className={`inline-flex cursor-pointer items-center gap-1.5 rounded-md border px-2.5 py-1 text-xs font-medium transition-colors ${
            activeView === LIVE_RUN_VIEWS.TIMELINE
              ? "border-(--border-strong) bg-(--bg-elevated) text-(--text-primary)"
              : "border-transparent text-(--text-muted) hover:bg-(--bg-elevated)/60 hover:text-(--text-primary)"
          }`}
        >
          <Clock className="h-3.5 w-3.5 text-amber-500" />
          <span>{t("tabs.timeline")}</span>
        </button>

        <button
          type="button"
          onClick={() => onSelectView(LIVE_RUN_VIEWS.CACHE_DOCTOR)}
          className={`inline-flex cursor-pointer items-center gap-1.5 rounded-md border px-2.5 py-1 text-xs font-medium transition-colors ${
            activeView === LIVE_RUN_VIEWS.CACHE_DOCTOR
              ? "border-(--border-strong) bg-(--bg-elevated) text-(--text-primary)"
              : "border-transparent text-(--text-muted) hover:bg-(--bg-elevated)/60 hover:text-(--text-primary)"
          }`}
        >
          <DatabaseZap className="h-3.5 w-3.5 text-emerald-500" />
          <span>{t("tabs.cacheDoctor")}</span>
        </button>
      </div>
    </div>
  );
}
