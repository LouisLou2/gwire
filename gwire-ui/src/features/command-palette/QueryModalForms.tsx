import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { Flame, GitBranch } from "lucide-react";
import { Button } from "@/components/ui/button";
import { searchPaletteEntries, type PaletteEntry } from "./paletteUtils";
import { useTabsStore } from "@/store/tabsStore";
import { BLAST_GRANULARITIES, type BlastGranularity } from "@/types";

export function PathQueryForm({
  runId,
  initialFrom,
  initialTo,
  allEntries,
  haystack,
  onClose
}: {
  runId: string;
  initialFrom?: string;
  initialTo?: string;
  allEntries: PaletteEntry[];
  haystack: string[];
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const [fromVal, setFromVal] = useState(initialFrom ?? "");
  const [toVal, setToVal] = useState(initialTo ?? "");
  const [allPaths, setAllPaths] = useState(false);
  const [focusedField, setFocusedField] = useState<"from" | "to" | null>("to");

  const suggestions = useMemo(() => {
    const query = focusedField === "from" ? fromVal : focusedField === "to" ? toVal : "";
    if (!query.trim()) return [];
    return searchPaletteEntries(allEntries, haystack, query).slice(0, 8);
  }, [allEntries, haystack, focusedField, fromVal, toVal]);

  const submit = () => {
    if (!toVal.trim()) return;
    void useTabsStore.getState().openWhyPathTab(runId, fromVal.trim() || null, toVal.trim(), allPaths, {
      pinned: true
    });
    onClose();
  };

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        submit();
      }}
      className="space-y-3 p-4 text-xs"
    >
      <div className="space-y-1">
        <label className="block font-medium text-(--text-secondary)">{t("query.fromLabel")}</label>
        <input
          value={fromVal}
          onFocus={() => setFocusedField("from")}
          onChange={(e) => setFromVal(e.target.value)}
          placeholder={t("query.fromPlaceholder")}
          className="gwire-input"
        />
      </div>

      <div className="space-y-1">
        <label className="block font-medium text-(--text-secondary)">{t("query.toLabel")}</label>
        <input
          autoFocus
          value={toVal}
          onFocus={() => setFocusedField("to")}
          onChange={(e) => setToVal(e.target.value)}
          placeholder={t("query.toPlaceholder")}
          className="gwire-input"
        />
      </div>

      {suggestions.length > 0 && focusedField && (
        <div className="gwire-list-card-scroll max-h-36">
          {suggestions.map((item) => (
            <button
              key={`${item.kind}:${item.id}`}
              type="button"
              onClick={() => {
                if (focusedField === "from") setFromVal(item.id);
                else setToVal(item.id);
              }}
              className="flex w-full cursor-pointer items-center justify-between gap-2 px-2.5 py-1.5 text-left font-mono-tabular hover:bg-(--bg-elevated)"
            >
              <span className="truncate text-(--text-primary)">{item.id}</span>
              <span className="shrink-0 text-(--text-muted)">{item.kind}</span>
            </button>
          ))}
        </div>
      )}

      <div className="flex items-center justify-between pt-1">
        <label className="inline-flex cursor-pointer items-center gap-2 text-(--text-secondary)">
          <input
            type="checkbox"
            checked={allPaths}
            onChange={(e) => setAllPaths(e.target.checked)}
            className="accent-zinc-800 dark:accent-zinc-200"
          />
          <span>{t("query.traceAllPaths")}</span>
        </label>
        <Button type="submit" variant="primary" disabled={!toVal.trim()}>
          <GitBranch className="h-3.5 w-3.5" />
          {t("query.runPath")}
        </Button>
      </div>
    </form>
  );
}

export function BlastQueryForm({
  runId,
  initialTarget,
  allEntries,
  haystack,
  onClose
}: {
  runId: string;
  initialTarget?: string;
  allEntries: PaletteEntry[];
  haystack: string[];
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const [target, setTarget] = useState(initialTarget ?? "");
  const [granularity, setGranularity] = useState<BlastGranularity>(BLAST_GRANULARITIES.MODULE);

  const suggestions = useMemo(() => {
    if (!target.trim()) return [];
    return searchPaletteEntries(allEntries, haystack, target).slice(0, 8);
  }, [allEntries, haystack, target]);

  const submit = () => {
    if (!target.trim()) return;
    void useTabsStore.getState().openBlastRadiusTab(runId, target.trim(), granularity, {
      pinned: true
    });
    onClose();
  };

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        submit();
      }}
      className="space-y-3 p-4 text-xs"
    >
      <div className="space-y-1">
        <label className="block font-medium text-(--text-secondary)">{t("query.blastTargetLabel")}</label>
        <input
          autoFocus
          value={target}
          onChange={(e) => setTarget(e.target.value)}
          placeholder={t("query.blastTargetPlaceholder")}
          className="gwire-input"
        />
      </div>

      {suggestions.length > 0 && (
        <div className="gwire-list-card-scroll max-h-36">
          {suggestions.map((item) => (
            <button
              key={`${item.kind}:${item.id}`}
              type="button"
              onClick={() => {
                setTarget(item.id);
                setGranularity(item.kind === "module" ? "module" : "task");
              }}
              className="flex w-full cursor-pointer items-center justify-between gap-2 px-2.5 py-1.5 text-left font-mono-tabular hover:bg-(--bg-elevated)"
            >
              <span className="truncate text-(--text-primary)">{item.id}</span>
              <span className="shrink-0 text-(--text-muted)">{item.kind}</span>
            </button>
          ))}
        </div>
      )}

      <div className="flex items-center justify-between pt-1">
        <div className="gwire-segmented">
          {([BLAST_GRANULARITIES.MODULE, BLAST_GRANULARITIES.TASK] as const).map((g) => (
            <button
              key={g}
              type="button"
              onClick={() => setGranularity(g)}
              className={`cursor-pointer rounded px-2.5 py-1 text-xs ${
                granularity === g
                  ? "bg-(--accent) text-(--accent-fg)"
                  : "text-(--text-muted) hover:text-(--text-primary)"
              }`}
            >
              {g === "module" ? t("query.granularityModules") : t("query.granularityTasks")}
            </button>
          ))}
        </div>
        <Button type="submit" variant="primary" disabled={!target.trim()}>
          <Flame className="h-3.5 w-3.5" />
          {t("query.runBlast")}
        </Button>
      </div>
    </form>
  );
}
