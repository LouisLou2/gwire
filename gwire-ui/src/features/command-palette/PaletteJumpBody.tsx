import { useRef } from "react";
import { useTranslation } from "react-i18next";
import { Box, Layers } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import {
  Command,
  CommandEmpty,
  CommandInput,
  CommandItem,
  CommandList
} from "@/components/ui/command";
import { PALETTE_FILTERS, type PaletteFilterKind } from "@/types";
import { renderHighlighted, type PaletteEntry } from "./paletteUtils";

const FILTER_LABEL_KEY: Record<PaletteFilterKind, string> = {
  all: "palette.filterAll",
  modules: "palette.filterModules",
  tasks: "palette.filterTasks"
};

interface PaletteJumpBodyProps {
  query: string;
  onQueryChange: (val: string) => void;
  filter: PaletteFilterKind;
  onFilterChange: (filter: PaletteFilterKind) => void;
  filtered: PaletteEntry[];
  onActivateEntry: (entry: PaletteEntry, openModule: boolean) => void;
}

export function PaletteJumpBody({
  query,
  onQueryChange,
  filter,
  onFilterChange,
  filtered,
  onActivateEntry
}: PaletteJumpBodyProps) {
  const { t } = useTranslation();
  const shiftHeldRef = useRef(false);

  return (
    <Command
      shouldFilter={false}
      loop
      onKeyDown={(e) => {
        shiftHeldRef.current = e.shiftKey;
      }}
      onKeyUp={(e) => {
        shiftHeldRef.current = e.shiftKey;
      }}
    >
      <CommandInput
        autoFocus
        value={query}
        onValueChange={onQueryChange}
        placeholder={t("palette.placeholder")}
      />

      <div className="flex items-center gap-1.5 border-b border-(--border) bg-(--bg-elevated)/40 px-4 py-1.5">
        {PALETTE_FILTERS.map((chip) => (
          <button
            key={chip}
            type="button"
            onClick={() => onFilterChange(chip)}
            className={
              filter === chip
                ? "gwire-chip-active"
                : "gwire-chip border-transparent bg-transparent text-(--text-muted) hover:bg-(--bg-hover)"
            }
          >
            {t(FILTER_LABEL_KEY[chip])}
          </button>
        ))}
      </div>

      <CommandList>
        {filtered.length === 0 ? (
          <CommandEmpty>{t("palette.empty")}</CommandEmpty>
        ) : (
          filtered.slice(0, 150).map((entry) => (
            <CommandItem
              key={`${entry.kind}:${entry.id}`}
              value={`${entry.kind}:${entry.id}`}
              onMouseDown={(e) => {
                shiftHeldRef.current = e.shiftKey;
              }}
              onSelect={() => onActivateEntry(entry, shiftHeldRef.current)}
            >
              <div className="flex min-w-0 items-center gap-2">
                {entry.kind === "module" ? (
                  <Layers className="gwire-muted-icon" />
                ) : (
                  <Box className="gwire-muted-icon" />
                )}
                <span className="gwire-mono-title text-xs">
                  {renderHighlighted(entry.id, entry.ranges)}
                </span>
              </div>
              <Badge>
                {t(entry.kind === "module" ? "palette.moduleBadge" : "palette.taskBadge")}
              </Badge>
            </CommandItem>
          ))
        )}
      </CommandList>

      <div className="border-t border-(--border) bg-(--bg-elevated)/40 px-4 py-2 text-xs text-(--text-muted)">
        {t("palette.hintSelect")}
      </div>
    </Command>
  );
}
