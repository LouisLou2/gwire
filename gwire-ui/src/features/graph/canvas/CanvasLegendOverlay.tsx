import { Loader2 } from "lucide-react";
import { useTranslation } from "react-i18next";

export function CanvasDirectionLegend({ show }: { show: boolean }) {
  const { t } = useTranslation();
  if (!show) return null;
  return (
    <div className="pointer-events-none absolute bottom-3 left-3 z-20 flex items-center gap-3 rounded-md border border-(--border) bg-(--bg-surface)/95 px-2.5 py-1.5 text-xs shadow-sm backdrop-blur-xs">
      <span className="inline-flex items-center gap-1.5 text-(--text-secondary)">
        <span className="h-2.5 w-2.5 rounded-full bg-blue-600 dark:bg-blue-400" />
        {t("canvas.legendOutgoing")}
      </span>
      <span className="inline-flex items-center gap-1.5 text-(--text-secondary)">
        <span className="h-2.5 w-2.5 rounded-full bg-amber-600 dark:bg-amber-400" />
        {t("canvas.legendIncoming")}
      </span>
    </div>
  );
}

export function CanvasLayoutStatus({
  pending,
  empty
}: {
  pending: boolean;
  empty: boolean;
}) {
  const { t } = useTranslation();
  return (
    <>
      {pending && (
        <div className="pointer-events-none absolute right-3 bottom-3 z-20 inline-flex items-center gap-1.5 rounded-md border border-(--border) bg-(--bg-surface)/95 px-2.5 py-1 text-xs text-(--text-muted) shadow-sm">
          <Loader2 className="h-3.5 w-3.5 animate-spin" />
          <span>{t("canvas.layoutPending")}</span>
        </div>
      )}
      {empty && (
        <div className="pointer-events-none absolute inset-0 flex items-center justify-center text-xs text-(--text-muted)">
          {t("canvas.emptyCanvas")}
        </div>
      )}
    </>
  );
}
