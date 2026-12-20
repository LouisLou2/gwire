import type { ReactNode } from "react";
import uFuzzy from "@leeoniya/ufuzzy";
import type { UiSnapshotPayload } from "@/types";

export interface PaletteEntry {
  kind: "module" | "task";
  id: string;
  module: string;
  ranges?: number[];
}

const FUZZY = new uFuzzy({ intraMode: 1, intraIns: 8 });

export function buildPaletteIndex(payload: UiSnapshotPayload): {
  allEntries: PaletteEntry[];
  haystack: string[];
} {
  const mods: PaletteEntry[] = payload.modules.modules.map((m) => ({
    kind: "module",
    id: m.module,
    module: m.module
  }));
  const tasks: PaletteEntry[] = payload.snapshot.nodes.map((n) => ({
    kind: "task",
    id: n.path,
    module: n.module
  }));
  const allEntries = [...mods, ...tasks];
  return { allEntries, haystack: allEntries.map((e) => e.id) };
}

export function searchPaletteEntries(
  allEntries: PaletteEntry[],
  haystack: string[],
  query: string
): PaletteEntry[] {
  const trimmed = query.trim();
  if (!trimmed) return allEntries;
  const [idxs, info, order] = FUZZY.search(haystack, trimmed, 1, 5000);
  if (!idxs || idxs.length === 0) return [];
  if (info && order) {
    return order.map((pos) => ({
      ...allEntries[info.idx[pos]],
      ranges: info.ranges[pos]
    }));
  }
  return idxs.map((idx) => allEntries[idx]);
}

export function renderHighlighted(text: string, ranges?: number[]): ReactNode {
  if (!ranges || ranges.length === 0) return text;
  const parts: ReactNode[] = [];
  let cursor = 0;
  for (let i = 0; i < ranges.length; i += 2) {
    const start = ranges[i];
    const end = ranges[i + 1];
    if (start > cursor) parts.push(text.slice(cursor, start));
    parts.push(
      <mark key={`${start}-${end}`} className="rounded bg-blue-500/20 px-0.5 text-(--text-primary)">
        {text.slice(start, end)}
      </mark>
    );
    cursor = end;
  }
  if (cursor < text.length) parts.push(text.slice(cursor));
  return parts;
}
