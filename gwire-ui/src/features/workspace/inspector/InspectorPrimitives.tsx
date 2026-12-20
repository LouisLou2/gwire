import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { Crosshair } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { CollapsibleList, Section } from "@/components/data/DataPrimitives";

export interface ChipEntry {
  key: string;
  label: string;
  title?: string;
}

export function InspectorHeader({
  badges,
  title,
  titleTooltip,
  subtitle,
  locateLabel,
  onLocate,
  children
}: {
  badges: ReactNode;
  title?: string;
  titleTooltip?: string;
  subtitle?: ReactNode;
  locateLabel: string;
  onLocate: () => void;
  children?: ReactNode;
}) {
  return (
    <div className="space-y-2.5 border-b border-(--border) pb-3">
      <div className="flex items-center justify-between gap-2">
        <div className="flex min-w-0 items-center gap-1.5">
          {badges}
          {title && (
            <span
              className="truncate font-mono-tabular text-sm font-semibold text-(--text-primary)"
              title={titleTooltip ?? title}
            >
              {title}
            </span>
          )}
        </div>
        <Button variant="ghost" onClick={onLocate}>
          <Crosshair className="h-3.5 w-3.5" />
          {locateLabel}
        </Button>
      </div>
      {subtitle}
      {children}
    </div>
  );
}

export function ConfigChipList({
  title,
  primary,
  secondary = [],
  expanded,
  onToggle,
  expandLabel,
  emptyText
}: {
  title: string;
  primary: readonly ChipEntry[];
  secondary?: readonly ChipEntry[];
  expanded?: boolean;
  onToggle?: () => void;
  expandLabel?: string;
  emptyText?: string;
}) {
  const { t } = useTranslation();
  if (primary.length === 0 && secondary.length === 0) return null;

  return (
    <Section title={title}>
      <div className="flex flex-wrap gap-1.5">
        {primary.length > 0 ? (
          primary.map((item) => (
            <Badge key={item.key} className="max-w-full truncate" title={item.title ?? item.label}>
              {item.label}
            </Badge>
          ))
        ) : (
          emptyText && <span className="text-xs text-(--text-muted)">{emptyText}</span>
        )}
        {expanded &&
          secondary.map((item) => (
            <Badge key={item.key} className="max-w-full truncate" title={item.title ?? item.label}>
              {item.label}
            </Badge>
          ))}
      </div>
      {secondary.length > 0 && onToggle && (
        <div className="pt-1">
          <button
            type="button"
            onClick={onToggle}
            className="cursor-pointer text-xs text-(--text-muted) underline hover:text-(--text-primary)"
          >
            {expanded ? t("common.showLess") : expandLabel ?? t("common.showAll", { count: secondary.length })}
          </button>
        </div>
      )}
    </Section>
  );
}

export function RelationListCard<T>({
  title,
  icon,
  items,
  defaultCount,
  expanded,
  onToggle,
  emptyText,
  renderItem
}: {
  title: string;
  icon?: ReactNode;
  items: readonly T[];
  defaultCount?: number;
  expanded: boolean;
  onToggle: () => void;
  emptyText?: string;
  renderItem: (item: T, index: number) => ReactNode;
}) {
  return (
    <Section title={title} icon={icon}>
      <CollapsibleList
        items={items}
        defaultCount={defaultCount}
        expanded={expanded}
        onToggle={onToggle}
        emptyText={emptyText}
        renderItem={renderItem}
      />
    </Section>
  );
}

export function ConfigsSection({
  primary,
  secondary,
  expanded,
  onToggle
}: {
  primary: string[];
  secondary: string[];
  expanded: boolean;
  onToggle: () => void;
}) {
  const { t } = useTranslation();
  return (
    <ConfigChipList
      title={t("inspector.primaryConfigs")}
      primary={primary.map((cfg) => ({ key: cfg, label: cfg }))}
      secondary={secondary.map((cfg) => ({ key: cfg, label: cfg }))}
      expanded={expanded}
      onToggle={onToggle}
      expandLabel={t("inspector.additionalConfigs", { count: secondary.length })}
      emptyText={t("inspector.noItems")}
    />
  );
}
