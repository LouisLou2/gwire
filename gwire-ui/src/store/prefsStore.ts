import { create } from "zustand";
import i18n from "@/i18n";
import { savePrefs } from "@/api/client";
import { THEME_MODES, type ThemeMode, type UiPreferences } from "@/types";

const MIN_FONT_SCALE = 80;
const MAX_FONT_SCALE = 150;
const MIN_INSPECTOR_WIDTH = 280;
const MAX_INSPECTOR_WIDTH = 2400;
const MIN_LEFT_RAIL_WIDTH = 220;
const MAX_LEFT_RAIL_WIDTH = 420;

const DEFAULT_PREFS: UiPreferences = {
  theme: "system",
  fontScale: 100,
  language: "en",
  layoutDirection: "LR",
  externalNodeMode: "stubs",
  hideTransitiveEdges: true,
  inspectorWidth: 400,
  sidebarCollapsed: false,
  leftRailWidth: 260,
  leftRailCollapsed: false,
  ideScheme: "idea"
};

export function resolveTheme(mode: ThemeMode): "light" | "dark" {
  if (mode === "light" || mode === "dark") return mode;
  return window.matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light";
}

function clampFontScale(raw: number | undefined): number {
  const n = typeof raw === "number" && Number.isFinite(raw) ? Math.round(raw) : 100;
  return Math.min(MAX_FONT_SCALE, Math.max(MIN_FONT_SCALE, n));
}

function clampInspectorWidth(raw: number | undefined): number {
  const n = typeof raw === "number" && Number.isFinite(raw) ? Math.round(raw) : 400;
  return Math.min(MAX_INSPECTOR_WIDTH, Math.max(MIN_INSPECTOR_WIDTH, n));
}

function clampLeftRailWidth(raw: number | undefined): number {
  const n = typeof raw === "number" && Number.isFinite(raw) ? Math.round(raw) : 260;
  return Math.min(MAX_LEFT_RAIL_WIDTH, Math.max(MIN_LEFT_RAIL_WIDTH, n));
}

function applyDomPrefs(next: UiPreferences): "light" | "dark" {
  const resolved = resolveTheme(next.theme);
  const scale = clampFontScale(next.fontScale);
  document.documentElement.classList.toggle("dark", resolved === "dark");
  document.documentElement.style.setProperty("--ui-scale", `${((13 * scale) / 100).toFixed(2)}px`);
  if (i18n.language !== next.language) {
    void i18n.changeLanguage(next.language);
  }
  return resolved;
}

let saveTimer: number | null = null;

interface PrefsState {
  prefs: UiPreferences;
  resolvedTheme: "light" | "dark";
  hydratePrefs: (loaded: UiPreferences) => void;
  updatePrefs: (patch: Partial<UiPreferences>) => void;
  toggleInspector: () => void;
  toggleLeftRail: () => void;
  cycleTheme: () => void;
  syncSystemTheme: () => void;
}

export const usePrefsStore = create<PrefsState>((set, get) => ({
  prefs: DEFAULT_PREFS,
  resolvedTheme: resolveTheme("system"),

  hydratePrefs: (loaded) => {
    const scale = clampFontScale(loaded.fontScale);
    const width = clampInspectorWidth(loaded.inspectorWidth);
    const normalized: UiPreferences = {
      ...DEFAULT_PREFS,
      ...loaded,
      fontScale: scale,
      inspectorWidth: width,
      sidebarCollapsed: Boolean(loaded.sidebarCollapsed),
      leftRailWidth: clampLeftRailWidth(loaded.leftRailWidth),
      leftRailCollapsed: Boolean(loaded.leftRailCollapsed),
      ideScheme: loaded.ideScheme ?? "idea"
    };
    const resolvedTheme = applyDomPrefs(normalized);
    set({ prefs: normalized, resolvedTheme });
  },

  updatePrefs: (patch) => {
    const prev = get().prefs;
    const scale = clampFontScale(patch.fontScale ?? prev.fontScale);
    const width = clampInspectorWidth(patch.inspectorWidth ?? prev.inspectorWidth);
    const next: UiPreferences = {
      ...prev,
      ...patch,
      fontScale: scale,
      inspectorWidth: width,
      leftRailWidth: clampLeftRailWidth(patch.leftRailWidth ?? prev.leftRailWidth)
    };
    const resolvedTheme = applyDomPrefs(next);
    set({ prefs: next, resolvedTheme });

    if (saveTimer !== null) window.clearTimeout(saveTimer);
    saveTimer = window.setTimeout(() => {
      void savePrefs(next).catch(() => {});
    }, 250);
  },

  toggleInspector: () => {
    const { prefs, updatePrefs } = get();
    updatePrefs({ sidebarCollapsed: !prefs.sidebarCollapsed });
  },

  toggleLeftRail: () => {
    const { prefs, updatePrefs } = get();
    updatePrefs({ leftRailCollapsed: !prefs.leftRailCollapsed });
  },

  cycleTheme: () => {
    const { prefs, updatePrefs } = get();
    const idx = THEME_MODES.indexOf(prefs.theme);
    const nextTheme = THEME_MODES[(idx + 1) % THEME_MODES.length];
    updatePrefs({ theme: nextTheme });
  },

  syncSystemTheme: () => {
    const { prefs } = get();
    if (prefs.theme !== "system") return;
    set({ resolvedTheme: applyDomPrefs(prefs) });
  }
}));
