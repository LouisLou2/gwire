import { useTranslation } from "react-i18next";
import { Flame, GitBranch, GitCompareArrows, Layers, Pin, X } from "lucide-react";
import { useRunsStore } from "@/store/runsStore";
import { useTabsStore } from "@/store/tabsStore";
import { DOCUMENT_TAB_KINDS } from "@/types";

export function DocumentTabBar() {
  const { t } = useTranslation();

  const activeRunId = useRunsStore((s) => s.activeRunId);
  const runTabs = useTabsStore((s) => (activeRunId ? s.byRunId[activeRunId] : undefined));
  const activateTab = useTabsStore((s) => s.activateTab);
  const pinTab = useTabsStore((s) => s.pinTab);
  const closeTab = useTabsStore((s) => s.closeTab);

  if (!activeRunId || !runTabs) return null;

  const visibleOrder = runTabs.tabOrder.filter((tabId) => {
    const kind = runTabs.tabs[tabId]?.kind;
    return (
      kind === DOCUMENT_TAB_KINDS.MODULES ||
      kind === DOCUMENT_TAB_KINDS.MODULE_TASKS ||
      kind === DOCUMENT_TAB_KINDS.WHY_PATH ||
      kind === DOCUMENT_TAB_KINDS.BLAST_RADIUS ||
      kind === DOCUMENT_TAB_KINDS.DIFF
    );
  });

  return (
    <div className="flex h-9 shrink-0 items-center justify-between gap-1 border-b border-(--border) bg-(--bg-surface) px-2">
      <div className="flex min-w-0 flex-1 items-center gap-1 overflow-x-auto">
        {visibleOrder.map((tabId) => {
          const tab = runTabs.tabs[tabId];
          if (!tab) return null;
          const isActive = runTabs.activeTabId === tabId;
          const label = tab.kind === DOCUMENT_TAB_KINDS.MODULES ? t("tabs.modules") : tab.title;

          return (
            <div
              key={tabId}
              className={`group flex h-7 max-w-52 shrink-0 items-center gap-1 rounded-md border px-2 text-xs transition-colors ${
                isActive
                  ? "border-(--border-strong) bg-(--bg-canvas) text-(--text-primary) shadow-xs"
                  : "border-transparent text-(--text-muted) hover:bg-(--bg-elevated) hover:text-(--text-primary)"
              }`}
            >
              <button
                type="button"
                onClick={() => activateTab(activeRunId, tabId)}
                onDoubleClick={() => {
                  if (!tab.pinned) pinTab(activeRunId, tabId);
                }}
                className={`flex min-w-0 flex-1 cursor-pointer items-center gap-1.5 text-left ${
                  !tab.pinned ? "italic" : "font-medium"
                }`}
                title={!tab.pinned ? t("tabs.previewTooltip") : label}
              >
                {tab.kind === DOCUMENT_TAB_KINDS.DIFF ? (
                  <GitCompareArrows className="gwire-muted-icon-sm" />
                ) : tab.kind === DOCUMENT_TAB_KINDS.WHY_PATH ? (
                  <GitBranch className="h-3 w-3 shrink-0 text-blue-600 dark:text-blue-400" />
                ) : tab.kind === DOCUMENT_TAB_KINDS.BLAST_RADIUS ? (
                  <Flame className="h-3 w-3 shrink-0 text-amber-600 dark:text-amber-400" />
                ) : (
                  <Layers className="gwire-muted-icon-sm" />
                )}
                <span className="truncate font-mono-tabular">{label}</span>
              </button>

              {!tab.pinned && (
                <button
                  type="button"
                  title={t("tabs.pinTab")}
                  onClick={() => pinTab(activeRunId, tabId)}
                  className="cursor-pointer rounded p-0.5 text-(--text-muted) hover:bg-(--bg-hover) hover:text-(--text-primary)"
                >
                  <Pin className="h-3 w-3" />
                </button>
              )}

              {tab.closable && (
                <button
                  type="button"
                  title={t("tabs.closeTab")}
                  onClick={() => closeTab(activeRunId, tabId)}
                  className="cursor-pointer rounded p-0.5 text-(--text-muted) hover:bg-(--bg-hover) hover:text-(--text-primary)"
                >
                  <X className="h-3 w-3" />
                </button>
              )}
            </div>
          );
        })}
      </div>
    </div>
  );
}
