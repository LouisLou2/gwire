import { useTranslation } from "react-i18next";
import { Layers, Maximize2, Route } from "lucide-react";
import { Button } from "@/components/ui/button";
import { formatDurationMs } from "@/lib/utils";
import { TRACE_JOIN_STATUSES, type RuntimeCriticalPathReport } from "@/types";

interface TimelineToolbarProps {
  groupByModule: boolean;
  onToggleGroupByModule: () => void;
  hideUpToDate: boolean;
  onToggleHideUpToDate: () => void;
  showTransforms: boolean;
  onToggleTransforms: () => void;
  highlightCriticalPath: boolean;
  onToggleCriticalPath: () => void;
  criticalPath: RuntimeCriticalPathReport | null | undefined;
  onResetZoom: () => void;
}

export function TimelineToolbar({
  groupByModule,
  onToggleGroupByModule,
  hideUpToDate,
  onToggleHideUpToDate,
  showTransforms,
  onToggleTransforms,
  highlightCriticalPath,
  onToggleCriticalPath,
  criticalPath,
  onResetZoom
}: TimelineToolbarProps) {
  const { t } = useTranslation();
  const cpAvailable =
    criticalPath != null &&
    criticalPath.status !== TRACE_JOIN_STATUSES.UNAVAILABLE &&
    criticalPath.criticalPathMs != null;

  return (
    <div className="gwire-toolbar h-10 shrink-0 flex-nowrap overflow-x-auto bg-(--bg-elevated)/40">
      <div className="flex shrink-0 items-center gap-2">
        {cpAvailable && (
          <span className="shrink-0 whitespace-nowrap font-mono-tabular text-xs text-(--text-secondary)">
            {t("trace.criticalPathSummary", {
              ms: formatDurationMs(criticalPath.criticalPathMs ?? 0),
              count: criticalPath.nodes.length
            })}
          </span>
        )}
      </div>

      <div className="flex shrink-0 items-center gap-1.5">
        <Button variant={groupByModule ? "primary" : "default"} onClick={onToggleGroupByModule}>
          <Layers className="h-3.5 w-3.5" />
          <span>{t("trace.groupByModule")}</span>
        </Button>

        <Button variant={hideUpToDate ? "primary" : "default"} onClick={onToggleHideUpToDate}>
          <span>{t("trace.hideUpToDate")}</span>
        </Button>

        <Button variant={showTransforms ? "primary" : "default"} onClick={onToggleTransforms}>
          <span>{t("trace.showTransforms")}</span>
        </Button>

        <Button
          variant={highlightCriticalPath && cpAvailable ? "primary" : "default"}
          disabled={!cpAvailable}
          title={
            cpAvailable
              ? t("trace.runtimeCriticalPathTooltip")
              : t("trace.criticalPathUnavailableTooltip")
          }
          onClick={onToggleCriticalPath}
        >
          <Route className="h-3.5 w-3.5" />
          <span>{t("trace.runtimeCriticalPathShort")}</span>
        </Button>

        <Button variant="default" title={t("trace.resetZoom")} onClick={onResetZoom}>
          <Maximize2 className="h-3.5 w-3.5" />
          <span>{t("trace.resetZoom")}</span>
        </Button>
      </div>
    </div>
  );
}
