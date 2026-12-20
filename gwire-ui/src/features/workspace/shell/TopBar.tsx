import { useTranslation } from "react-i18next";
import {
  Activity,
  GitBranch,
  Layers,
  Monitor,
  Moon,
  PanelLeftClose,
  PanelLeftOpen,
  PanelRightClose,
  PanelRightOpen,
  RefreshCw,
  Search,
  Stethoscope,
  Sun
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { ProjectInfoPopover, SettingsPopover } from "@/features/workspace/menus/TopBarPopovers";
import { usePrefsStore } from "@/store/prefsStore";
import { useRunsStore } from "@/store/runsStore";
import { useSurfaceStore } from "@/store/surfaceStore";
import { WORKSPACE_SURFACES, type WorkspaceSurface } from "@/types";

export function TopBar() {
  const { t } = useTranslation();

  const activeRunId = useRunsStore((s) => s.activeRunId);
  const activeRun = useRunsStore((s) => (s.activeRunId ? s.runsById[s.activeRunId] : undefined));
  const refreshing = useRunsStore((s) => s.refreshing);
  const setPaletteOpen = useRunsStore((s) => s.setPaletteOpen);
  const openPaletteWithPreset = useRunsStore((s) => s.openPaletteWithPreset);
  const refreshActiveRun = useRunsStore((s) => s.refreshActiveRun);

  const activeSurface = useSurfaceStore((s) => s.activeSurface);
  const setSurface = useSurfaceStore((s) => s.setSurface);

  const theme = usePrefsStore((s) => s.prefs.theme);
  const leftRailCollapsed = usePrefsStore((s) => Boolean(s.prefs.leftRailCollapsed));
  const inspectorCollapsed = usePrefsStore((s) => Boolean(s.prefs.sidebarCollapsed));
  const cycleTheme = usePrefsStore((s) => s.cycleTheme);
  const toggleLeftRail = usePrefsStore((s) => s.toggleLeftRail);
  const toggleInspector = usePrefsStore((s) => s.toggleInspector);

  const ThemeIcon = theme === "light" ? Sun : theme === "dark" ? Moon : Monitor;
  const traceCount = activeRun?.traces.length ?? 0;

  const surfaces: Array<{
    id: WorkspaceSurface;
    label: string;
    icon: typeof Layers;
    badge?: number;
  }> = [
    { id: WORKSPACE_SURFACES.ARCHITECTURE, label: t("surface.architecture"), icon: Layers },
    { id: WORKSPACE_SURFACES.DIAGNOSTICS, label: t("surface.diagnostics"), icon: Stethoscope },
    {
      id: WORKSPACE_SURFACES.LIVE_RUN,
      label: t("surface.liveRun"),
      icon: Activity,
      badge: traceCount > 0 ? traceCount : undefined
    }
  ];

  return (
    <header className="flex h-11 shrink-0 items-center justify-between gap-2 border-b border-(--border) bg-(--bg-surface) px-3">
      <div className="flex min-w-0 items-center gap-2">
        {activeSurface === WORKSPACE_SURFACES.ARCHITECTURE && (
          <Button
            variant="ghost"
            size="icon"
            title={t("topbar.toggleLeftRail")}
            onClick={toggleLeftRail}
          >
            {leftRailCollapsed ? (
              <PanelLeftOpen className="h-3.5 w-3.5" />
            ) : (
              <PanelLeftClose className="h-3.5 w-3.5" />
            )}
          </Button>
        )}

        <span className="font-mono-tabular text-sm font-bold tracking-tight text-(--text-primary)">
          gwire
        </span>

        {activeRun && <ProjectInfoPopover run={activeRun} />}
      </div>

      <nav
        aria-label={t("surface.navLabel")}
        className="flex shrink-0 items-center gap-0.5 rounded-md border border-(--border) bg-(--bg-elevated) p-0.5"
      >
        {surfaces.map(({ id, label, icon: Icon, badge }) => {
          const isActive = activeSurface === id;
          return (
            <button
              key={id}
              type="button"
              onClick={() => setSurface(id)}
              className={`inline-flex h-6 cursor-pointer items-center gap-1.5 rounded px-2.5 text-xs font-medium transition-colors ${
                isActive
                  ? "bg-(--bg-surface) text-(--text-primary) shadow-xs"
                  : "text-(--text-muted) hover:text-(--text-primary)"
              }`}
            >
              <Icon className="h-3.5 w-3.5 shrink-0" />
              <span className="whitespace-nowrap">{label}</span>
              {badge !== undefined && (
                <span className="rounded bg-(--bg-elevated) px-1 font-mono-tabular text-xs text-(--text-secondary)">
                  {badge}
                </span>
              )}
            </button>
          );
        })}
      </nav>

      <div className="flex shrink-0 items-center gap-1.5">
        <button
          type="button"
          onClick={() => setPaletteOpen(true)}
          className="inline-flex h-7 cursor-pointer items-center gap-2 rounded-md border border-(--border) bg-(--bg-elevated) px-2.5 text-xs text-(--text-muted) hover:border-(--border-strong) hover:text-(--text-primary)"
        >
          <Search className="h-3.5 w-3.5" />
          <span className="hidden xl:inline">{t("topbar.commandPlaceholder")}</span>
          <kbd className="rounded border border-(--border) bg-(--bg-surface) px-1 font-mono-tabular text-xs">
            {t("topbar.shortcutHint")}
          </kbd>
        </button>

        <Button
          variant="default"
          disabled={!activeRunId}
          title={t("topbar.newQueryTooltip")}
          onClick={() => openPaletteWithPreset({ mode: "path" })}
        >
          <GitBranch className="h-3.5 w-3.5" />
          <span className="hidden lg:inline">{t("topbar.newQuery")}</span>
        </Button>

        <Button
          variant="default"
          onClick={() => void refreshActiveRun()}
          disabled={!activeRunId || refreshing}
          title={t("topbar.refresh")}
        >
          <RefreshCw className={`h-3.5 w-3.5 ${refreshing ? "animate-spin" : ""}`} />
          <span className="hidden xl:inline">
            {refreshing ? t("topbar.refreshing") : t("topbar.refresh")}
          </span>
        </Button>

        <Button
          variant="default"
          size="icon"
          title={`${t("appearance.theme")}: ${t(`appearance.${theme}`)}`}
          onClick={cycleTheme}
        >
          <ThemeIcon className="h-3.5 w-3.5" />
        </Button>

        <SettingsPopover />

        <Button
          variant="default"
          title={t("topbar.toggleInspector")}
          onClick={toggleInspector}
        >
          {inspectorCollapsed ? (
            <PanelRightOpen className="h-3.5 w-3.5" />
          ) : (
            <PanelRightClose className="h-3.5 w-3.5" />
          )}
          <span className="hidden lg:inline">{t("tabs.inspector")}</span>
        </Button>
      </div>
    </header>
  );
}
