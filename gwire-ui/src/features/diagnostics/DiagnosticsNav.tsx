import { useTranslation } from "react-i18next";
import { Boxes, Flame, GitBranch, Network, RefreshCw, ShieldAlert } from "lucide-react";
import type { DiagnosticsCategoryId } from "@/store/surfaceStore";

interface DiagnosticsNavItem {
  id: DiagnosticsCategoryId;
  label: string;
  count: number;
  icon: typeof RefreshCw;
}

export function DiagnosticsNav({
  activeCategory,
  onSelect,
  counts
}: {
  activeCategory: DiagnosticsCategoryId;
  onSelect: (id: DiagnosticsCategoryId) => void;
  counts: Record<DiagnosticsCategoryId, number>;
}) {
  const { t } = useTranslation();

  const items: DiagnosticsNavItem[] = [
    { id: "cycles", label: t("diagnostics.navCycles"), count: counts.cycles, icon: RefreshCw },
    { id: "api-exposure", label: t("diagnostics.navApiExposure"), count: counts["api-exposure"], icon: ShieldAlert },
    { id: "blast-footprint", label: t("diagnostics.navBlastFootprint"), count: counts["blast-footprint"], icon: Flame },
    { id: "plugins", label: t("diagnostics.navPlugins"), count: counts.plugins, icon: Boxes },
    { id: "explicit-wiring", label: t("diagnostics.navExplicitWiring"), count: counts["explicit-wiring"], icon: GitBranch },
    { id: "coupling-hubs", label: t("diagnostics.navCouplingHubs"), count: counts["coupling-hubs"], icon: Network }
  ];

  return (
    <aside className="flex w-60 shrink-0 flex-col border-r border-(--border) bg-(--bg-surface)">
      <div className="gwire-panel-header">
        <span className="gwire-panel-title">{t("diagnostics.navTitle")}</span>
      </div>
      <nav className="flex-1 space-y-0.5 overflow-y-auto p-2">
        {items.map(({ id, label, count, icon: Icon }) => {
          const isActive = activeCategory === id;
          return (
            <button
              key={id}
              type="button"
              onClick={() => onSelect(id)}
              className={`flex w-full cursor-pointer items-center justify-between gap-2 rounded-md px-2.5 py-2 text-left text-xs transition-colors ${
                isActive
                  ? "bg-(--bg-elevated) font-medium text-(--text-primary)"
                  : "text-(--text-secondary) hover:bg-(--bg-elevated)/60 hover:text-(--text-primary)"
              }`}
            >
              <span className="flex min-w-0 items-center gap-2">
                <Icon className="h-3.5 w-3.5 shrink-0 text-(--text-muted)" />
                <span className="truncate">{label}</span>
              </span>
              <span
                className={`shrink-0 rounded px-1.5 py-0.5 font-mono-tabular text-xs ${
                  isActive
                    ? "bg-(--bg-surface) text-(--text-primary)"
                    : "bg-(--bg-elevated) text-(--text-muted)"
                }`}
              >
                {count}
              </span>
            </button>
          );
        })}
      </nav>
    </aside>
  );
}
