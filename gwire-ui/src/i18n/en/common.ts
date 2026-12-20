export const commonEn = {
  common: {
    showAll: "Show all ({{count}})",
    showLess: "Show less",
    filterPlaceholder: "Filter items...",
    showingCount: "{{shown}} / {{total}}",
    noMatches: "No matching items.",
    showDownstream: "Show {{count}} downstream tasks",
    hideDownstream: "Hide downstream tasks"
  },
  app: {
    loading: "Loading dependency snapshot...",
    loadError: "Failed to load dependency snapshot",
    retry: "Retry"
  },
  surface: {
    navLabel: "Primary workspace views",
    architecture: "Architecture",
    diagnostics: "Diagnostics",
    liveRun: "Live Run"
  },
  liveRun: {
    emptyTitle: "No Live Execution Trace Recorded",
    emptyDesc: "Run a Gradle build through gwire to inspect concurrency timelines and root cache-miss diagnostics.",
    copyCommand: "Copy Command",
    copied: "Copied",
    linkedSnapshot: "Snapshot {{sha}}",
    joinPartialBadge: "{{status}} ({{count}} absent)"
  },
  topbar: {
    commandPlaceholder: "Search modules or tasks...",
    shortcutHint: "Ctrl+K",
    newQuery: "Query",
    newQueryTooltip: "Open Path / Blast / Diff query modal",
    projectInfo: "Snapshot Info",
    appearance: "Interface Settings",
    refresh: "Refresh Snapshot",
    refreshing: "Syncing...",
    toggleLeftRail: "Toggle Modules Rail (Ctrl+\\)",
    toggleInspector: "Toggle Inspector (Ctrl+B)",
    variant: "Variant",
    gradle: "Gradle",
    extractor: "Extractor",
    generated: "Generated",
    requestedRoots: "Requested Roots",
    hash: "Input Hash",
    switchSnapshot: "Cached Snapshots ({{count}})",
    tracesCount: "{{count}} traces"
  },
  appearance: {
    title: "Interface Settings",
    theme: "Theme",
    fontScale: "Font Scale",
    language: "Language",
    preferredIde: "Preferred IDE"
  },
  stale: {
    message: "Build inputs changed on disk ({{current}} != {{snapshot}}). Graph may be outdated.",
    action: "Sync with Gradle (3s warm ~ 30s cold)",
    syncing: "Running Gradle collector..."
  }
} as const;
