import { useRef, type ReactNode } from "react";
import { useVirtualizer } from "@tanstack/react-virtual";
import { Search, X } from "lucide-react";

export interface VirtualSortOption<S extends string> {
  id: S;
  label: string;
}

interface VirtualListProps<T, S extends string = string> {
  items: readonly T[];
  getItemKey: (item: T, index: number) => string;
  renderItem: (item: T, index: number) => ReactNode;
  estimateSize?: number;
  overscan?: number;
  heightClass?: string;
  dynamicHeight?: boolean;
  filterQuery?: string;
  onFilterChange?: (value: string) => void;
  filterPlaceholder?: string;
  countLabel?: string;
  sortOptions?: readonly VirtualSortOption<S>[];
  activeSort?: S;
  onSortChange?: (sort: S) => void;
  headerExtra?: ReactNode;
  emptyText?: string;
}

/**
 * Windowed list backed by `@tanstack/react-virtual` so hundreds of rows
 * stay 100% browsable with constant DOM overhead.
 */
export function VirtualList<T, S extends string = string>({
  items,
  getItemKey,
  renderItem,
  estimateSize = 56,
  overscan = 8,
  heightClass = "h-[min(62vh,560px)]",
  dynamicHeight = false,
  filterQuery,
  onFilterChange,
  filterPlaceholder,
  countLabel,
  sortOptions,
  activeSort,
  onSortChange,
  headerExtra,
  emptyText
}: VirtualListProps<T, S>) {
  const scrollRef = useRef<HTMLDivElement>(null);

  const virtualizer = useVirtualizer({
    count: items.length,
    getScrollElement: () => scrollRef.current,
    estimateSize: () => estimateSize,
    getItemKey: (index) => getItemKey(items[index], index),
    overscan
  });

  const hasControls =
    onFilterChange !== undefined ||
    (sortOptions && sortOptions.length > 0) ||
    countLabel !== undefined ||
    headerExtra !== undefined;

  return (
    <div className="overflow-hidden rounded-md border border-(--border) bg-(--bg-surface)">
      {hasControls && (
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-(--border) bg-(--bg-elevated)/50 px-3 py-2 text-xs">
          <div className="flex min-w-0 flex-1 flex-wrap items-center gap-2">
            {onFilterChange !== undefined && (
              <div className="gwire-search-box min-w-44 flex-1 sm:max-w-72">
                <Search className="gwire-muted-icon" />
                <input
                  value={filterQuery ?? ""}
                  onChange={(e) => onFilterChange(e.target.value)}
                  placeholder={filterPlaceholder}
                  className="w-full bg-transparent font-mono-tabular text-xs text-(--text-primary) placeholder:opacity-55 focus:outline-none"
                />
                {filterQuery && (
                  <button
                    type="button"
                    onClick={() => onFilterChange("")}
                    className="cursor-pointer text-(--text-muted) hover:text-(--text-primary)"
                  >
                    <X className="h-3 w-3" />
                  </button>
                )}
              </div>
            )}
            {countLabel && (
              <span className="shrink-0 font-mono-tabular text-xs text-(--text-muted)">
                {countLabel}
              </span>
            )}
          </div>

          <div className="flex shrink-0 flex-wrap items-center gap-1.5">
            {sortOptions && sortOptions.length > 0 && onSortChange && (
              <div className="gwire-segmented">
                {sortOptions.map((opt) => (
                  <button
                    key={opt.id}
                    type="button"
                    onClick={() => onSortChange(opt.id)}
                    className={`cursor-pointer rounded px-2 py-0.5 text-xs font-medium transition-colors ${
                      activeSort === opt.id
                        ? "bg-(--accent) text-(--accent-fg)"
                        : "text-(--text-muted) hover:text-(--text-primary)"
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
            )}
            {headerExtra}
          </div>
        </div>
      )}

      {items.length === 0 ? (
        <div className="px-3 py-6 text-center text-xs text-(--text-muted)">{emptyText}</div>
      ) : (
        <div ref={scrollRef} className={`${heightClass} overflow-y-auto`}>
          <div
            style={{
              height: `${virtualizer.getTotalSize()}px`,
              position: "relative",
              width: "100%"
            }}
          >
            {virtualizer.getVirtualItems().map((vItem) => {
              const item = items[vItem.index];
              return (
                <div
                  key={vItem.key}
                  data-index={vItem.index}
                  ref={dynamicHeight ? virtualizer.measureElement : undefined}
                  style={{
                    position: "absolute",
                    top: 0,
                    left: 0,
                    width: "100%",
                    transform: `translateY(${vItem.start}px)`
                  }}
                  className={vItem.index > 0 ? "border-t border-(--border)" : undefined}
                >
                  {renderItem(item, vItem.index)}
                </div>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
