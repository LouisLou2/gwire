import { useTranslation } from "react-i18next";
import { AlertTriangle, RefreshCw, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import type { UiStatusPayload } from "@/types";

interface StaleBannerProps {
  status: UiStatusPayload | null;
  refreshing: boolean;
  onRefresh: () => void;
}

export function StaleBanner({ status, refreshing, onRefresh }: StaleBannerProps) {
  const { t } = useTranslation();
  if (!status?.stale) return null;

  return (
    <div className="flex shrink-0 items-center justify-between gap-3 border-b border-amber-500/30 bg-amber-500/10 px-3 py-1.5 text-xs text-amber-800 dark:text-amber-300">
      <div className="flex min-w-0 items-center gap-2">
        <AlertTriangle className="h-3.5 w-3.5 shrink-0" />
        <span className="truncate">
          {t("stale.message", {
            current: status.currentHash.slice(0, 8),
            snapshot: status.snapshotHash.slice(0, 8)
          })}
        </span>
      </div>
      <Button variant="default" onClick={onRefresh} disabled={refreshing || status.refreshing}>
        <RefreshCw className={`h-3 w-3 ${refreshing || status.refreshing ? "animate-spin" : ""}`} />
        {refreshing || status.refreshing ? t("stale.syncing") : t("stale.action")}
      </Button>
    </div>
  );
}

export function CrossRunNoticeBanner({
  notice,
  activeRunId,
  onSwitchRun,
  onDismiss
}: {
  notice: { id: number; targetRunId?: string; message: string } | null;
  activeRunId: string;
  onSwitchRun: (targetRunId: string) => void;
  onDismiss: () => void;
}) {
  const { t } = useTranslation();
  if (!notice) return null;

  return (
    <div className="flex items-center justify-between gap-2 border-b border-amber-500/30 bg-amber-500/10 px-4 py-1.5 text-xs text-amber-800 dark:text-amber-200">
      <span>{notice.message}</span>
      <div className="flex items-center gap-2">
        {notice.targetRunId && notice.targetRunId !== activeRunId && (
          <Button size="sm" variant="primary" onClick={() => onSwitchRun(notice.targetRunId!)}>
            {t("rail.switchToTargetRun")}
          </Button>
        )}
        <button
          type="button"
          onClick={onDismiss}
          className="cursor-pointer rounded p-0.5 hover:bg-amber-500/20"
        >
          <X className="h-3.5 w-3.5" />
        </button>
      </div>
    </div>
  );
}
