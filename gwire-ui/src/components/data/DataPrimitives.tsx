import { useState, type ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { ChevronDown, ChevronRight } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { EDGE_PROVENANCES, type EdgeProvenance } from "@/types";

const PROVENANCE_BADGE_VARIANT: Record<EdgeProvenance, "observed" | "declared" | "inferred"> = {
  [EDGE_PROVENANCES.OBSERVED]: "observed",
  [EDGE_PROVENANCES.DECLARED]: "declared",
  [EDGE_PROVENANCES.INFERRED]: "inferred"
};

export function ProvenanceBadge({
  provenance,
  count
}: {
  provenance: EdgeProvenance;
  count?: number;
}) {
  return (
    <Badge variant={PROVENANCE_BADGE_VARIANT[provenance]}>
      {count !== undefined ? `${provenance} ${count}` : provenance}
    </Badge>
  );
}

export function StatRow({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-2 text-xs">
      <span className="text-(--text-muted)">{label}</span>
      <span className="gwire-mono-title">{value}</span>
    </div>
  );
}

export function StatBox({ label, value }: { label: string; value: number }) {
  return (
    <div className="rounded-md border border-(--border) bg-(--bg-surface) px-3 py-2 text-xs">
      <div className="text-(--text-muted)">{label}</div>
      <div className="mt-0.5 font-mono-tabular text-base font-semibold text-(--text-primary)">
        {value.toLocaleString()}
      </div>
    </div>
  );
}

export function StatGrid({
  items
}: {
  items: readonly { label: string; value: ReactNode }[];
}) {
  if (items.length === 0) return null;
  return (
    <div className="flex flex-wrap gap-3 font-mono-tabular text-xs text-(--text-secondary)">
      {items.map((item) => (
        <span key={item.label}>
          {item.label}: <strong>{item.value}</strong>
        </span>
      ))}
    </div>
  );
}

interface EmptyStateProps {
  icon?: ReactNode;
  title?: string;
  description: string;
  tone?: "muted" | "success" | "error";
  compact?: boolean;
}

const TONE_CLASS: Record<NonNullable<EmptyStateProps["tone"]>, string> = {
  muted: "border-(--border) bg-(--bg-surface) text-(--text-muted)",
  success: "border-emerald-500/25 bg-emerald-500/10 text-emerald-800 dark:text-emerald-200",
  error: "border-red-500/30 bg-red-500/10 text-red-700 dark:text-red-300"
};

export function EmptyState({
  icon,
  title,
  description,
  tone = "muted",
  compact = true
}: EmptyStateProps) {
  if (compact) {
    return (
      <div className={`flex items-start gap-2 rounded-md border px-3 py-2 text-xs ${TONE_CLASS[tone]}`}>
        {icon && <span className="mt-0.5 shrink-0">{icon}</span>}
        <div className="min-w-0 space-y-0.5">
          {title && <div className="font-medium text-(--text-primary)">{title}</div>}
          <div className="leading-relaxed">{description}</div>
        </div>
      </div>
    );
  }

  return (
    <div className="flex flex-col items-center justify-center px-6 py-10 text-center text-xs">
      {icon && <div className="mb-2 text-(--text-muted)">{icon}</div>}
      {title && <div className="mb-1 font-semibold text-(--text-primary)">{title}</div>}
      <p className="max-w-xs leading-relaxed text-(--text-muted)">{description}</p>
    </div>
  );
}

interface SectionProps {
  title: string;
  icon?: ReactNode;
  right?: ReactNode;
  collapsible?: boolean;
  expanded?: boolean;
  onToggle?: () => void;
  children: ReactNode;
}

export function Section({
  title,
  icon,
  right,
  collapsible = false,
  expanded = true,
  onToggle,
  children
}: SectionProps) {
  return (
    <section className="space-y-2.5 border-b border-(--border) pb-4 last:border-b-0 last:pb-0">
      <div className="flex items-center justify-between gap-2">
        {collapsible ? (
          <button
            type="button"
            onClick={onToggle}
            className="flex min-w-0 cursor-pointer items-center gap-1.5 text-left text-xs font-semibold text-(--text-secondary) hover:text-(--text-primary)"
          >
            {expanded ? <ChevronDown className="h-3.5 w-3.5 shrink-0" /> : <ChevronRight className="h-3.5 w-3.5 shrink-0" />}
            {icon}
            <span className="truncate">{title}</span>
          </button>
        ) : (
          <h3 className="flex min-w-0 items-center gap-1.5 text-xs font-semibold text-(--text-secondary)">
            {icon}
            <span className="truncate">{title}</span>
          </h3>
        )}
        {right && <div className="flex shrink-0 items-center gap-1.5">{right}</div>}
      </div>
      {(!collapsible || expanded) && children}
    </section>
  );
}

interface CollapsibleListProps<T> {
  items: readonly T[];
  defaultCount?: number;
  expanded?: boolean;
  onToggle?: () => void;
  renderItem: (item: T, index: number) => ReactNode;
  emptyText?: string;
}

export function CollapsibleList<T>({
  items,
  defaultCount = 5,
  expanded: controlledExpanded,
  onToggle,
  renderItem,
  emptyText
}: CollapsibleListProps<T>) {
  const { t } = useTranslation();
  const [localExpanded, setLocalExpanded] = useState(false);

  if (items.length === 0) {
    return emptyText ? <div className="py-1 text-xs text-(--text-muted)">{emptyText}</div> : null;
  }

  const isExpanded = controlledExpanded ?? localExpanded;
  const toggle = onToggle ?? (() => setLocalExpanded((prev) => !prev));
  const hasOverflow = items.length > defaultCount;
  const visible = hasOverflow && !isExpanded ? items.slice(0, defaultCount) : items;

  return (
    <div className="space-y-1.5">
      <div className="gwire-list-card">
        {visible.map((item, idx) => renderItem(item, idx))}
      </div>
      {hasOverflow && (
        <button
          type="button"
          onClick={toggle}
          className="cursor-pointer px-1 py-0.5 text-xs font-medium text-(--text-muted) underline hover:text-(--text-primary)"
        >
          {isExpanded ? t("common.showLess") : t("common.showAll", { count: items.length })}
        </button>
      )}
    </div>
  );
}
