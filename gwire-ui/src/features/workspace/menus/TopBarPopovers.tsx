import { useTranslation } from "react-i18next";
import { AlertTriangle, Check, GitBranch, GitCompareArrows, Info, Loader2, Minus, Plus, SlidersHorizontal } from "lucide-react";
import { StatRow } from "@/components/data/DataPrimitives";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue
} from "@/components/ui/select";
import { usePrefsStore } from "@/store/prefsStore";
import { useRunsStore } from "@/store/runsStore";
import { useTabsStore } from "@/store/tabsStore";
import {
  IDE_SCHEMES,
  LANGUAGE_CODES,
  type BuildRun,
  type IdeScheme,
  type LanguageCode
} from "@/types";

const LANGUAGE_LABELS: Record<LanguageCode, string> = {
  en: "English",
  "zh-CN": "简体中文"
};

const IDE_LABELS: Record<IdeScheme, string> = {
  idea: "IntelliJ / AS",
  vscode: "VS Code"
};

export function ProjectInfoPopover({ run }: { run: BuildRun }) {
  const { t } = useTranslation();
  const runOrder = useRunsStore((s) => s.runOrder);
  const runsById = useRunsStore((s) => s.runsById);
  const activeRunId = useRunsStore((s) => s.activeRunId);
  const switchingRunId = useRunsStore((s) => s.switchingRunId);
  const highlightedRunId = useRunsStore((s) => s.highlightedRunId);
  const switchRun = useRunsStore((s) => s.switchRun);
  const openDiffTab = useTabsStore((s) => s.openDiffTab);
  const snapshot = run.snapshot;
  const meta = run.meta;
  const rootName = meta.rootProject.split("/").pop() || meta.rootProject;
  const variant = snapshot?.modules.activeVariant;

  return (
    <Popover>
      <PopoverTrigger asChild>
        <button
          type="button"
          className="inline-flex cursor-pointer items-center gap-1.5 rounded-md border border-(--border) bg-(--bg-elevated) px-2.5 py-1 text-xs text-(--text-secondary) hover:border-(--border-strong)"
        >
          <Info className="h-3.5 w-3.5 text-(--text-muted)" />
          <span className="max-w-40 truncate font-mono-tabular font-medium text-(--text-primary)">
            {rootName}
          </span>
          {meta.gitBranch && (
            <span className="hidden items-center gap-1 font-mono-tabular text-(--text-muted) sm:inline-flex">
              <GitBranch className="h-3 w-3" />
              {meta.gitBranch}
              {meta.gitShortSha ? `@${meta.gitShortSha}` : ""}
            </span>
          )}
          {variant && <Badge variant="declared">{variant}</Badge>}
        </button>
      </PopoverTrigger>
      <PopoverContent align="start" className="w-96 space-y-2.5 text-xs">
        <div className="flex items-center justify-between border-b border-(--border) pb-1.5">
          <span className="font-semibold text-(--text-primary)">{t("topbar.projectInfo")}</span>
          <span className="font-mono-tabular text-(--text-muted)">
            v{snapshot?.snapshot.schemaVersion ?? 1}
          </span>
        </div>
        <StatRow label={t("topbar.gradle")} value={meta.gradleVersion ?? "-"} />
        <StatRow label={t("topbar.extractor")} value={meta.extractorVersion ?? "-"} />
        <StatRow label={t("topbar.variant")} value={variant ?? "-"} />
        <StatRow label={t("topbar.generated")} value={meta.generatedAt ?? "-"} />
        <StatRow label={t("topbar.hash")} value={meta.id.slice(0, 12)} />
        <div>
          <div className="mb-1 text-(--text-muted)">{t("topbar.requestedRoots")}</div>
          <div className="flex flex-wrap gap-1">
            {meta.requestedTasks.map((task) => (
              <Badge key={task}>{task}</Badge>
            ))}
          </div>
        </div>
        {runOrder.length > 0 && (
          <div className="space-y-1.5 border-t border-(--border) pt-2">
            <div className="font-medium text-(--text-muted)">
              {t("topbar.switchSnapshot", { count: runOrder.length })}
            </div>
            <div className="gwire-list-card-scroll max-h-52">
              {runOrder.map((id) => {
                const entry = runsById[id];
                if (!entry) return null;
                const isActive = id === activeRunId;
                const label = entry.meta.gitBranch
                  ? `${entry.meta.gitBranch}${entry.meta.gitShortSha ? `@${entry.meta.gitShortSha}` : ""}`
                  : `@${id.slice(0, 8)}`;
                return (
                  <div
                    key={id}
                    className={`flex items-center justify-between gap-2 px-2.5 py-2 ${
                      id === highlightedRunId ? "bg-amber-500/15" : isActive ? "bg-(--bg-elevated)" : ""
                    }`}
                  >
                    <button
                      type="button"
                      onClick={() => void switchRun(id)}
                      className="min-w-0 flex-1 cursor-pointer text-left"
                    >
                      <div className="flex items-center gap-1.5 font-mono-tabular font-semibold text-(--text-primary)">
                        <span className="truncate">{label}</span>
                        {entry.meta.hooksFired === false && (
                          <span title={t("rail.hooksNotFiredTooltip")}>
                            <AlertTriangle className="h-3 w-3 shrink-0 text-amber-500" />
                          </span>
                        )}
                        {entry.traces.length > 0 && (
                          <Badge>{t("topbar.tracesCount", { count: entry.traces.length })}</Badge>
                        )}
                      </div>
                      <div className="truncate font-mono-tabular text-xs text-(--text-muted)">
                        {entry.meta.requestedTasks.join(", ") || "-"}
                      </div>
                    </button>
                    <div className="flex shrink-0 items-center gap-1">
                      {!isActive && activeRunId && (
                        <button
                          type="button"
                          title={t("rail.compareAction")}
                          onClick={() => void openDiffTab(activeRunId, id, { pinned: true })}
                          className="inline-flex cursor-pointer items-center gap-1 rounded border border-(--border) bg-(--bg-surface) px-1.5 py-0.5 text-xs text-(--text-secondary) hover:text-(--text-primary)"
                        >
                          <GitCompareArrows className="h-3 w-3" />
                          <span>{t("rail.compare")}</span>
                        </button>
                      )}
                      {switchingRunId === id ? (
                        <Loader2 className="h-3.5 w-3.5 animate-spin text-(--text-muted)" />
                      ) : (
                        isActive && <Check className="h-3.5 w-3.5 text-emerald-500" />
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        )}
      </PopoverContent>
    </Popover>
  );
}

export function SettingsPopover() {
  const { t } = useTranslation();
  const fontScale = usePrefsStore((s) => s.prefs.fontScale ?? 100);
  const language = usePrefsStore((s) => s.prefs.language);
  const ideScheme = usePrefsStore((s) => s.prefs.ideScheme ?? "idea");
  const updatePrefs = usePrefsStore((s) => s.updatePrefs);

  return (
    <Popover>
      <PopoverTrigger asChild>
        <Button variant="default" size="icon" title={t("topbar.appearance")}>
          <SlidersHorizontal className="h-3.5 w-3.5" />
        </Button>
      </PopoverTrigger>
      <PopoverContent align="end" className="w-76 space-y-3.5 text-xs">
        <div className="font-semibold text-(--text-primary)">{t("appearance.title")}</div>

        <div className="space-y-1.5">
          <div className="flex items-center justify-between">
            <span className="text-(--text-muted)">{t("appearance.fontScale")}</span>
            <span className="font-mono-tabular font-semibold text-(--text-primary)">{fontScale}%</span>
          </div>
          <div className="flex items-center gap-2">
            <Button
              size="icon"
              disabled={fontScale <= 80}
              onClick={() => updatePrefs({ fontScale: Math.max(80, fontScale - 10) })}
            >
              <Minus className="h-3 w-3" />
            </Button>
            <input
              type="range"
              min={80}
              max={150}
              step={10}
              value={fontScale}
              onChange={(e) => updatePrefs({ fontScale: Number(e.target.value) })}
              className="w-full cursor-pointer accent-zinc-800 dark:accent-zinc-200"
            />
            <Button
              size="icon"
              disabled={fontScale >= 150}
              onClick={() => updatePrefs({ fontScale: Math.min(150, fontScale + 10) })}
            >
              <Plus className="h-3 w-3" />
            </Button>
          </div>
        </div>

        <div className="space-y-1.5">
          <div className="text-(--text-muted)">{t("appearance.language")}</div>
          <Select
            value={language}
            onValueChange={(val) => updatePrefs({ language: val as LanguageCode })}
          >
            <SelectTrigger aria-label={t("appearance.language")}>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {LANGUAGE_CODES.map((lang) => (
                <SelectItem key={lang} value={lang}>
                  {LANGUAGE_LABELS[lang]}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        <div className="space-y-1.5">
          <div className="text-(--text-muted)">{t("appearance.preferredIde")}</div>
          <Select
            value={ideScheme}
            onValueChange={(val) => updatePrefs({ ideScheme: val as IdeScheme })}
          >
            <SelectTrigger aria-label={t("appearance.preferredIde")}>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {IDE_SCHEMES.map((scheme) => (
                <SelectItem key={scheme} value={scheme}>
                  {IDE_LABELS[scheme]}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      </PopoverContent>
    </Popover>
  );
}
