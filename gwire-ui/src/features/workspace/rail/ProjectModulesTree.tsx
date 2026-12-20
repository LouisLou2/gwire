import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { ArrowUpRight, ChevronDown, ChevronRight, Folder, Layers, Search } from "lucide-react";
import { buildModuleTree, type ModuleTreeNode } from "./moduleTreeBuilder";
import { useRunsStore } from "@/store/runsStore";
import { useTabsStore } from "@/store/tabsStore";

export function ProjectModulesTree() {
  const { t } = useTranslation();
  const [filterText, setFilterText] = useState("");
  const [collapsedGroups, setCollapsedGroups] = useState<Record<string, boolean>>({});

  const activeRunId = useRunsStore((s) => s.activeRunId);
  const modules = useRunsStore((s) =>
    s.activeRunId ? s.runsById[s.activeRunId]?.snapshot?.modules.modules ?? [] : []
  );

  const filteredModules = useMemo(() => {
    const q = filterText.trim().toLowerCase();
    if (!q) return modules;
    return modules.filter((m) => m.module.toLowerCase().includes(q));
  }, [modules, filterText]);

  const tree = useMemo(() => buildModuleTree(filteredModules), [filteredModules]);
  const toggleGroup = (key: string) =>
    setCollapsedGroups((prev) => ({ ...prev, [key]: !prev[key] }));

  return (
    <section className="flex min-h-0 flex-1 flex-col">
      <div className="flex h-9 shrink-0 items-center justify-between border-b border-(--border) px-3">
        <span className="text-xs font-semibold uppercase tracking-wide text-(--text-muted)">
          {t("rail.modulesTitle")}
        </span>
        <span className="font-mono-tabular text-xs text-(--text-muted)">{modules.length}</span>
      </div>

      <div className="border-b border-(--border) px-2.5 py-2">
        <div className="gwire-search-box">
          <Search className="gwire-muted-icon" />
          <input
            value={filterText}
            onChange={(e) => setFilterText(e.target.value)}
            placeholder={t("rail.filterModulesPlaceholder")}
            className="w-full bg-transparent font-mono-tabular text-xs text-(--text-primary) placeholder:opacity-55 focus:outline-none"
          />
        </div>
      </div>

      <div className="flex-1 divide-y divide-(--border) overflow-y-auto">
        {tree.length === 0 ? (
          <div className="px-3 py-4 text-xs text-(--text-muted)">{t("rail.noMatchingModules")}</div>
        ) : (
          tree.map((node) => (
            <TreeRow
              key={node.key}
              node={node}
              depth={0}
              runId={activeRunId ?? ""}
              collapsedGroups={collapsedGroups}
              onToggleGroup={toggleGroup}
            />
          ))
        )}
      </div>
    </section>
  );
}

function TreeRow({
  node,
  depth,
  runId,
  collapsedGroups,
  onToggleGroup
}: {
  node: ModuleTreeNode;
  depth: number;
  runId: string;
  collapsedGroups: Record<string, boolean>;
  onToggleGroup: (key: string) => void;
}) {
  const { t } = useTranslation();
  const hasChildren = node.children.length > 0;
  const expanded = !collapsedGroups[node.key];

  return (
    <>
      <div
        className="group flex items-center justify-between gap-1.5 py-1.5 pr-2 hover:bg-(--bg-elevated)/70"
        style={{ paddingLeft: `${depth * 14 + 8}px` }}
      >
        <div className="flex min-w-0 flex-1 items-center gap-1.5">
          {hasChildren ? (
            <button
              type="button"
              onClick={() => onToggleGroup(node.key)}
              className="cursor-pointer rounded p-0.5 text-(--text-muted) hover:text-(--text-primary)"
            >
              {expanded ? (
                <ChevronDown className="h-3.5 w-3.5" />
              ) : (
                <ChevronRight className="h-3.5 w-3.5" />
              )}
            </button>
          ) : (
            <span className="w-4 shrink-0" />
          )}

          {node.summary ? (
            <button
              type="button"
              onClick={() => {
                if (!runId) return;
                useTabsStore.getState().locate({ runId, kind: "module", module: node.summary!.module });
              }}
              onContextMenu={(e) => {
                if (!runId) return;
                e.preventDefault();
                useTabsStore.getState().openContextMenu({
                  x: e.clientX,
                  y: e.clientY,
                  ref: { runId, kind: "module", module: node.summary!.module }
                });
              }}
              onDoubleClick={() => {
                if (!runId) return;
                useTabsStore.getState().openModuleTasksTab(runId, node.summary!.module);
              }}
              className="flex min-w-0 flex-1 cursor-pointer items-center justify-between gap-1.5 text-left"
            >
              <span className="flex min-w-0 items-center gap-1.5">
                <Layers className="gwire-muted-icon" />
                <span className="truncate font-mono-tabular text-xs font-medium text-(--text-primary) group-hover:underline">
                  {node.segment}
                </span>
              </span>
              <span className="shrink-0 font-mono-tabular text-xs text-(--text-muted)">
                {node.summary.taskCount}t
              </span>
            </button>
          ) : (
            <button
              type="button"
              onClick={() => onToggleGroup(node.key)}
              className="flex min-w-0 flex-1 cursor-pointer items-center gap-1.5 text-left font-mono-tabular text-xs text-(--text-muted)"
            >
              <Folder className="h-3.5 w-3.5 shrink-0" />
              <span className="truncate">{node.segment}</span>
            </button>
          )}
        </div>

        {node.summary && (
          <button
            type="button"
            title={t("overview.drillModule")}
            onClick={() => {
              if (!runId) return;
              useTabsStore.getState().openModuleTasksTab(runId, node.summary!.module);
            }}
            className="cursor-pointer rounded p-1 text-(--text-muted) opacity-65 hover:bg-(--bg-hover) hover:text-(--text-primary) group-hover:opacity-100"
          >
            <ArrowUpRight className="h-3.5 w-3.5" />
          </button>
        )}
      </div>

      {hasChildren &&
        expanded &&
        node.children.map((child) => (
          <TreeRow
            key={child.key}
            node={child}
            depth={depth + 1}
            runId={runId}
            collapsedGroups={collapsedGroups}
            onToggleGroup={onToggleGroup}
          />
        ))}
    </>
  );
}
