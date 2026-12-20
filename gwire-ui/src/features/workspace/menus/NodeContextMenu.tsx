import { useEffect, useRef } from "react";
import { useTranslation } from "react-i18next";
import { Copy, Crosshair, Flame, FolderClosed, FolderOpen, GitBranch, Layers, Sparkles } from "lucide-react";
import {
  ContextMenu,
  ContextMenuContent,
  ContextMenuItem,
  ContextMenuSeparator,
  ContextMenuTrigger
} from "@/components/ui/context-menu";
import { useRunsStore } from "@/store/runsStore";
import { useTabsStore, type ContextMenuTarget } from "@/store/tabsStore";

export function NodeContextMenu({
  menu,
  activeTabId,
  activeRunId,
  availableNamespaces,
  onClose
}: {
  menu: ContextMenuTarget | null;
  activeTabId: string;
  activeRunId: string;
  availableNamespaces: string[];
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const triggerRef = useRef<HTMLSpanElement>(null);

  const ref = menu?.ref ?? null;
  const nsMenu = menu?.namespace ?? null;
  const targetPath =
    ref?.kind === "task"
      ? ref.taskPath
      : ref?.kind === "module" || ref?.kind === "stub"
        ? ref.module
        : null;

  useEffect(() => {
    if (!menu || (!targetPath && !nsMenu) || !triggerRef.current) return;
    triggerRef.current.dispatchEvent(
      new MouseEvent("contextmenu", {
        bubbles: true,
        cancelable: true,
        clientX: menu.x,
        clientY: menu.y
      })
    );
  }, [menu, targetPath, nsMenu]);

  const tabs = useTabsStore.getState();
  const runs = useRunsStore.getState();

  return (
    <ContextMenu
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
    >
      <ContextMenuTrigger
        ref={triggerRef}
        aria-hidden="true"
        className="pointer-events-none fixed top-0 left-0 h-0 w-0"
      />
      {nsMenu && (
        <ContextMenuContent>
          <ContextMenuItem
            onSelect={() => tabs.toggleNamespaceCollapsed(activeRunId, activeTabId, nsMenu.ns)}
          >
            {nsMenu.collapsed ? (
              <FolderOpen className="gwire-muted-icon" />
            ) : (
              <FolderClosed className="gwire-muted-icon" />
            )}
            <span className="truncate">
              {nsMenu.collapsed
                ? t("contextMenu.expandGroup", { ns: nsMenu.ns })
                : t("contextMenu.collapseGroup", { ns: nsMenu.ns })}
            </span>
          </ContextMenuItem>
          <ContextMenuSeparator />
          <ContextMenuItem
            onSelect={() => tabs.setAllNamespacesCollapsed(activeRunId, activeTabId, availableNamespaces)}
          >
            <FolderClosed className="gwire-muted-icon" />
            <span className="truncate">{t("canvas.collapseNamespaces")}</span>
          </ContextMenuItem>
          <ContextMenuItem onSelect={() => tabs.setAllNamespacesCollapsed(activeRunId, activeTabId, [])}>
            <FolderOpen className="gwire-muted-icon" />
            <span className="truncate">{t("canvas.expandNamespaces")}</span>
          </ContextMenuItem>
        </ContextMenuContent>
      )}
      {!nsMenu && ref && targetPath && (
        <ContextMenuContent>
          <ContextMenuItem onSelect={() => tabs.inspect(ref)}>
            <Crosshair className="gwire-muted-icon" />
            <span className="truncate">{t("contextMenu.inspect")}</span>
          </ContextMenuItem>

          {(ref.kind === "module" || ref.kind === "stub") && (
            <ContextMenuItem
              onSelect={() => tabs.openModuleTasksTab(ref.runId, ref.module, { pinned: true })}
            >
              <Layers className="gwire-muted-icon" />
              <span className="truncate">{t("contextMenu.openModuleTasks")}</span>
            </ContextMenuItem>
          )}

          <ContextMenuSeparator />

          <ContextMenuItem
            onSelect={() => void tabs.openWhyPathTab(ref.runId, null, targetPath, false)}
          >
            <GitBranch className="gwire-muted-icon" />
            <span className="truncate">{t("contextMenu.whyIncluded")}</span>
          </ContextMenuItem>

          <ContextMenuItem
            onSelect={() => runs.openPaletteWithPreset({ mode: "path", from: targetPath, to: "" })}
          >
            <GitBranch className="gwire-muted-icon" />
            <span className="truncate">{t("contextMenu.pathFromHere")}</span>
          </ContextMenuItem>

          <ContextMenuItem
            onSelect={() => runs.openPaletteWithPreset({ mode: "path", from: "", to: targetPath })}
          >
            <GitBranch className="gwire-muted-icon" />
            <span className="truncate">{t("contextMenu.pathToHere")}</span>
          </ContextMenuItem>

          <ContextMenuItem onSelect={() => void tabs.openBlastRadiusTab(ref.runId, targetPath)}>
            <Flame className="gwire-muted-icon" />
            <span className="truncate">{t("contextMenu.blastRadius")}</span>
          </ContextMenuItem>

          <ContextMenuItem
            onSelect={() => void tabs.highlightInCurrentView(ref.runId, activeTabId, "blast", targetPath)}
          >
            <Sparkles className="gwire-muted-icon" />
            <span className="truncate">{t("contextMenu.highlightInView")}</span>
          </ContextMenuItem>

          <ContextMenuSeparator />

          <ContextMenuItem onSelect={() => void navigator.clipboard?.writeText(targetPath)}>
            <Copy className="gwire-muted-icon" />
            <span className="truncate">{t("contextMenu.copyPath")}</span>
          </ContextMenuItem>
        </ContextMenuContent>
      )}
    </ContextMenu>
  );
}
