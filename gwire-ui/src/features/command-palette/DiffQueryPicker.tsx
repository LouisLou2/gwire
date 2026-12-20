import { useTranslation } from "react-i18next";
import { GitCompareArrows } from "lucide-react";
import { useRunsStore } from "@/store/runsStore";
import { useTabsStore } from "@/store/tabsStore";

export function DiffQueryPicker({
  runId,
  onClose
}: {
  runId: string;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const runOrder = useRunsStore((s) => s.runOrder);
  const runsById = useRunsStore((s) => s.runsById);
  const baselines = runOrder.filter((id) => id !== runId);

  return (
    <div className="space-y-3 p-4 text-xs">
      <div className="font-medium text-(--text-secondary)">{t("query.diffSelectBaseline")}</div>
      {baselines.length === 0 ? (
        <div className="rounded-md border border-(--border) bg-(--bg-elevated) px-3 py-4 text-center text-(--text-muted)">
          {t("query.diffNeedTwoRuns")}
        </div>
      ) : (
        <div className="max-h-60 divide-y divide-(--border) overflow-y-auto rounded-md border bg-(--bg-canvas)">
          {baselines.map((id) => {
            const meta = runsById[id]?.meta;
            if (!meta) return null;
            const label = meta.gitBranch
              ? `${meta.gitBranch}${meta.gitShortSha ? `@${meta.gitShortSha}` : ""}`
              : id.slice(0, 12);
            return (
              <button
                key={id}
                type="button"
                onClick={() => {
                  void useTabsStore.getState().openDiffTab(runId, id, { pinned: true });
                  onClose();
                }}
                className="flex w-full cursor-pointer items-center justify-between gap-2 px-3 py-2 text-left hover:bg-(--bg-elevated)"
              >
                <div className="min-w-0">
                  <div className="truncate font-mono-tabular font-semibold text-(--text-primary)">
                    {label}
                  </div>
                  <div className="gwire-mono-muted">
                    {meta.requestedTasks.join(", ")}
                  </div>
                </div>
                <GitCompareArrows className="gwire-muted-icon" />
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
}
