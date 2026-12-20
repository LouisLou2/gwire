import { useEffect, useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { Dialog, DialogContent, DialogDescription, DialogTitle } from "@/components/ui/dialog";
import { PALETTE_MODES, useRunsStore, type PaletteMode } from "@/store/runsStore";
import { useTabsStore } from "@/store/tabsStore";
import { type PaletteFilterKind, type UiSnapshotPayload } from "@/types";
import { DiffQueryPicker } from "./DiffQueryPicker";
import { PaletteJumpBody } from "./PaletteJumpBody";
import { BlastQueryForm, PathQueryForm } from "./QueryModalForms";
import {
  buildPaletteIndex,
  searchPaletteEntries,
  type PaletteEntry
} from "./paletteUtils";

interface CommandPaletteProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  runId: string;
  payload: UiSnapshotPayload;
}

const MODE_LABEL_KEYS: Record<PaletteMode, string> = {
  jump: "palette.modeJump",
  path: "palette.modePath",
  blast: "palette.modeBlast",
  diff: "palette.modeDiff"
};

export function CommandPalette({ open, onOpenChange, runId, payload }: CommandPaletteProps) {
  const { t } = useTranslation();
  const preset = useRunsStore((s) => s.palettePreset);

  const [mode, setMode] = useState<PaletteMode>("jump");
  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState<PaletteFilterKind>("all");

  const { allEntries, haystack } = useMemo(() => buildPaletteIndex(payload), [payload]);
  const matched = useMemo(
    () => searchPaletteEntries(allEntries, haystack, query),
    [allEntries, haystack, query]
  );

  const filtered = useMemo(() => {
    if (filter === "all") return matched;
    const wanted = filter === "modules" ? "module" : "task";
    return matched.filter((m) => m.kind === wanted);
  }, [matched, filter]);

  useEffect(() => {
    if (open) {
      setMode(preset?.mode ?? "jump");
    } else {
      setQuery("");
      setFilter("all");
    }
  }, [open, preset]);

  const activateEntry = (entry: PaletteEntry, openModule: boolean) => {
    const tabs = useTabsStore.getState();
    onOpenChange(false);
    if (openModule) {
      tabs.openModuleTasksTab(runId, entry.kind === "module" ? entry.id : entry.module, {
        pinned: true,
        selection:
          entry.kind === "task"
            ? { runId, kind: "task", taskPath: entry.id, module: entry.module }
            : null,
        dimCanvas: entry.kind === "task"
      });
      return;
    }
    tabs.locate(
      entry.kind === "task"
        ? { runId, kind: "task", taskPath: entry.id, module: entry.module }
        : { runId, kind: "module", module: entry.id }
    );
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="overflow-hidden p-0">
        <DialogTitle className="sr-only">{t("palette.title")}</DialogTitle>
        <DialogDescription className="sr-only">{t("palette.hintSelect")}</DialogDescription>

        <div className="flex items-center gap-1.5 border-b border-(--border) bg-(--bg-elevated)/60 px-4 py-2">
          {PALETTE_MODES.map((m) => (
            <button
              key={m}
              type="button"
              onClick={() => setMode(m)}
              className={mode === m ? "gwire-chip-active px-2.5 py-1" : "gwire-chip border-transparent bg-transparent px-2.5 py-1 text-(--text-muted) hover:bg-(--bg-hover) hover:text-(--text-primary)"}
            >
              {t(MODE_LABEL_KEYS[m])}
            </button>
          ))}
        </div>

        {mode === "path" && (
          <PathQueryForm
            runId={runId}
            initialFrom={preset?.from}
            initialTo={preset?.to}
            allEntries={allEntries}
            haystack={haystack}
            onClose={() => onOpenChange(false)}
          />
        )}
        {mode === "blast" && (
          <BlastQueryForm
            runId={runId}
            initialTarget={preset?.target}
            allEntries={allEntries}
            haystack={haystack}
            onClose={() => onOpenChange(false)}
          />
        )}
        {mode === "diff" && <DiffQueryPicker runId={runId} onClose={() => onOpenChange(false)} />}

        {mode === "jump" && (
          <PaletteJumpBody
            query={query}
            onQueryChange={setQuery}
            filter={filter}
            onFilterChange={setFilter}
            filtered={filtered}
            onActivateEntry={activateEntry}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}
