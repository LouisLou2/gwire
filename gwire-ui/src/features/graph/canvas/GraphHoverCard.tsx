import { Badge } from "@/components/ui/badge";
import type { GraphHoverData } from "@/features/graph/builders/graphHelpers";

interface GraphHoverCardProps {
  data: GraphHoverData;
  x: number;
  y: number;
  maxWidth: number;
  maxHeight: number;
}

export function GraphHoverCard({ data, x, y, maxWidth, maxHeight }: GraphHoverCardProps) {
  const left = Math.min(x + 14, Math.max(12, maxWidth - 320));
  const top = Math.min(y + 14, Math.max(12, maxHeight - 130));

  return (
    <div
      className="pointer-events-none absolute z-30 w-76 rounded-lg border border-(--border-strong) bg-(--bg-surface) p-2.5 text-xs text-(--text-primary) shadow-xl"
      style={{ left, top }}
    >
      <div className="flex items-center justify-between gap-2">
        <span className="truncate font-mono-tabular text-xs font-semibold text-(--text-primary)">
          {data.shortName}
        </span>
        <Badge className="shrink-0 text-[10px]">{data.badge}</Badge>
      </div>
      <div className="mt-1 truncate font-mono-tabular text-[11px] text-(--text-muted)">
        {data.fullPath}
      </div>
      {data.metrics.length > 0 && (
        <div className="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1 border-t border-(--border) pt-1.5 font-mono-tabular text-[11px]">
          {data.metrics.map((m) => (
            <span key={m.label} className="text-(--text-secondary)">
              <span className="text-(--text-muted)">{m.label}: </span>
              <span className="font-semibold text-(--text-primary)">{m.value}</span>
            </span>
          ))}
        </div>
      )}
    </div>
  );
}
