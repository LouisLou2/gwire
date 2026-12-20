import { lazy, Suspense, useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Activity, Check, Copy } from "lucide-react";
import { EmptyState } from "@/components/data/DataPrimitives";
import { useRunsStore } from "@/store/runsStore";
import { useSurfaceStore } from "@/store/surfaceStore";
import { useTraceStore } from "@/store/traceStore";
import { LIVE_RUN_VIEWS } from "@/types";
import { LiveRunContextBar } from "./LiveRunContextBar";

const TimelineTab = lazy(() =>
  import("@/features/timeline/components/TimelineTab").then((m) => ({ default: m.TimelineTab }))
);
const CacheDoctorTab = lazy(() =>
  import("@/features/cache-doctor/CacheDoctorTab").then((m) => ({ default: m.CacheDoctorTab }))
);

export function LiveRunWorkspace({ runId }: { runId: string }) {
  const { t } = useTranslation();
  const [copiedCmd, setCopiedCmd] = useState(false);

  const run = useRunsStore((s) => s.runsById[runId]);
  const runTraces = run?.traces ?? [];
  const requestedTasks = run?.meta.requestedTasks?.join(" ") || ":app:assembleDemoDebug";
  const commandSnippet = `gwire run ${requestedTasks}`;

  const activeView = useSurfaceStore((s) => s.liveRunView);
  const setLiveRunView = useSurfaceStore((s) => s.setLiveRunView);
  const storedTraceId = useSurfaceStore((s) => s.selectedTraceIdByRunId[runId] ?? null);
  const setSelectedTraceId = useSurfaceStore((s) => s.setSelectedTraceId);

  const activeTraceId =
    storedTraceId && runTraces.some((tr) => tr.traceId === storedTraceId)
      ? storedTraceId
      : runTraces[0]?.traceId ?? null;

  const trace = useTraceStore((s) => (activeTraceId ? s.tracesById[activeTraceId] : undefined));
  const criticalPath = useTraceStore((s) =>
    activeTraceId ? s.criticalPathById[activeTraceId] : undefined
  );
  const cacheDoctor = useTraceStore((s) =>
    activeTraceId ? s.cacheDoctorById[activeTraceId] : undefined
  );
  const loadTraceBundle = useTraceStore((s) => s.loadTraceBundle);

  useEffect(() => {
    if (activeTraceId) {
      void loadTraceBundle(runId, activeTraceId);
    }
  }, [runId, activeTraceId, loadTraceBundle]);

  if (!activeTraceId) {
    return (
      <div className="flex h-full items-center justify-center bg-(--bg-canvas) p-6">
        <div className="w-full max-w-lg space-y-3">
          <EmptyState
            icon={<Activity className="h-5 w-5" />}
            title={t("liveRun.emptyTitle")}
            description={t("liveRun.emptyDesc")}
          />
          <div className="flex items-center justify-between gap-2 rounded-md border border-(--border) bg-(--bg-surface) px-3 py-2 text-xs">
            <code className="truncate font-mono-tabular text-(--text-primary)">
              {commandSnippet}
            </code>
            <button
              type="button"
              onClick={() => {
                void navigator.clipboard?.writeText(commandSnippet);
                setCopiedCmd(true);
                window.setTimeout(() => setCopiedCmd(false), 1800);
              }}
              className="gwire-chip shrink-0"
            >
              {copiedCmd ? <Check className="h-3 w-3" /> : <Copy className="h-3 w-3" />}
              <span>{copiedCmd ? t("liveRun.copied") : t("liveRun.copyCommand")}</span>
            </button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="flex h-full min-h-0 flex-col bg-(--bg-canvas)">
      <LiveRunContextBar
        traces={runTraces}
        activeTraceId={activeTraceId}
        onSelectTrace={(id) => setSelectedTraceId(runId, id)}
        trace={trace}
        criticalPath={criticalPath}
        cacheDoctor={cacheDoctor}
        activeView={activeView}
        onSelectView={setLiveRunView}
      />

      <div className="min-h-0 flex-1">
        <Suspense fallback={<div className="gwire-empty-center">{t("trace.loading")}</div>}>
          {activeView === LIVE_RUN_VIEWS.TIMELINE ? (
            <TimelineTab runId={runId} activeTraceId={activeTraceId} />
          ) : (
            <CacheDoctorTab runId={runId} activeTraceId={activeTraceId} />
          )}
        </Suspense>
      </div>
    </div>
  );
}
