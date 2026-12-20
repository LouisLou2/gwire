import { useTranslation } from "react-i18next";
import { Badge } from "@/components/ui/badge";
import { formatDurationMs } from "@/lib/utils";
import { TASK_OUTCOMES } from "@/types";
import type { TimelineItem } from "../engine/lanePacker";

interface TimelineTooltipProps {
  item: TimelineItem;
  x: number;
  y: number;
  isCriticalPath: boolean;
}

export function TimelineTooltip({ item, x, y, isCriticalPath }: TimelineTooltipProps) {
  const { t } = useTranslation();

  return (
    <div
      style={{ left: Math.min(x + 12, window.innerWidth - 360), top: Math.max(12, y + 12) }}
      className="pointer-events-none fixed z-50 w-84 max-w-sm rounded-lg border border-(--border-strong) bg-(--bg-surface) p-2.5 text-xs shadow-xl"
    >
      <div className="flex items-center justify-between gap-2">
        <span className="truncate font-mono-tabular font-semibold text-(--text-primary)">
          {item.taskPath}
        </span>
        <span className="shrink-0 font-mono-tabular text-(--text-secondary)">
          {formatDurationMs(item.durationMs)}
        </span>
      </div>

      <div className="mt-1.5 flex flex-wrap items-center gap-1.5">
        <Badge
          variant={
            item.outcome === TASK_OUTCOMES.FROM_CACHE
              ? "observed"
              : item.outcome === TASK_OUTCOMES.EXECUTED || item.outcome === TASK_OUTCOMES.FAILED
                ? "declared"
                : "default"
          }
        >
          {item.outcome}
        </Badge>
        {item.kind === "task" && item.outcome === TASK_OUTCOMES.EXECUTED && (
          <Badge>{item.isIncremental ? t("trace.incremental") : t("trace.nonIncremental")}</Badge>
        )}
        {isCriticalPath && (
          <Badge variant="declared">{t("trace.runtimeCriticalPathShort")}</Badge>
        )}
      </div>

      {item.executionReasons.length > 0 && (
        <div className="mt-1.5 line-clamp-2 font-mono-tabular text-xs text-(--text-muted)">
          {item.executionReasons[0]}
        </div>
      )}
      {item.failureMessage && (
        <div className="mt-1 line-clamp-2 font-mono-tabular text-xs text-rose-600 dark:text-rose-400">
          {item.failureMessage}
        </div>
      )}
    </div>
  );
}
