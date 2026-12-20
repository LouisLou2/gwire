import { useEffect, type ReactNode } from "react";
import { Group, Panel, Separator, usePanelRef } from "react-resizable-panels";
import { usePrefsStore } from "@/store/prefsStore";

interface WorkspaceLayoutProps {
  leftRail: ReactNode;
  showLeftRail?: boolean;
  center: ReactNode;
  inspector: ReactNode;
}

export function WorkspaceLayout({
  leftRail,
  showLeftRail = true,
  center,
  inspector
}: WorkspaceLayoutProps) {
  const leftRailWidth = usePrefsStore((s) => s.prefs.leftRailWidth ?? 260);
  const leftRailCollapsed = usePrefsStore((s) => Boolean(s.prefs.leftRailCollapsed));
  const hideLeft = !showLeftRail || leftRailCollapsed;
  const inspectorWidth = usePrefsStore((s) => s.prefs.inspectorWidth ?? 400);
  const inspectorCollapsed = usePrefsStore((s) => Boolean(s.prefs.sidebarCollapsed));
  const updatePrefs = usePrefsStore((s) => s.updatePrefs);

  const leftPanelRef = usePanelRef();
  const rightPanelRef = usePanelRef();

  useEffect(() => {
    const panel = leftPanelRef.current;
    if (!panel) return;
    if (hideLeft && !panel.isCollapsed()) panel.collapse();
    else if (!hideLeft && panel.isCollapsed()) panel.expand();
  }, [hideLeft, leftPanelRef]);

  useEffect(() => {
    const panel = rightPanelRef.current;
    if (!panel) return;
    if (inspectorCollapsed && !panel.isCollapsed()) panel.collapse();
    else if (!inspectorCollapsed && panel.isCollapsed()) panel.expand();
  }, [inspectorCollapsed, rightPanelRef]);

  const handleLayoutChanged = (_layout: Record<string, number>, meta: { isUserInteraction: boolean }) => {
    if (!meta.isUserInteraction) return;
    const patch: Partial<ReturnType<typeof usePrefsStore.getState>["prefs"]> = {};
    const currentPrefs = usePrefsStore.getState().prefs;

    const leftPanel = leftPanelRef.current;
    if (leftPanel && showLeftRail) {
      const collapsed = leftPanel.isCollapsed();
      if (collapsed !== Boolean(currentPrefs.leftRailCollapsed)) {
        patch.leftRailCollapsed = collapsed;
      }
      if (!collapsed) {
        const px = Math.round(leftPanel.getSize().inPixels);
        if (px >= 200 && px !== currentPrefs.leftRailWidth) patch.leftRailWidth = px;
      }
    }

    const rightPanel = rightPanelRef.current;
    if (rightPanel) {
      const collapsed = rightPanel.isCollapsed();
      if (collapsed !== Boolean(currentPrefs.sidebarCollapsed)) {
        patch.sidebarCollapsed = collapsed;
      }
      if (!collapsed) {
        const px = Math.round(rightPanel.getSize().inPixels);
        if (px >= 240 && px !== (currentPrefs.inspectorWidth ?? 400)) {
          patch.inspectorWidth = px;
        }
      }
    }

    if (Object.keys(patch).length > 0) updatePrefs(patch);
  };

  return (
    <Group
      orientation="horizontal"
      onLayoutChanged={handleLayoutChanged}
      className="min-h-0 flex-1 overflow-hidden"
    >
      <Panel
        id="left-rail"
        panelRef={leftPanelRef}
        collapsible
        collapsedSize={0}
        minSize="220px"
        maxSize="420px"
        defaultSize={hideLeft ? 0 : `${leftRailWidth}px`}
        groupResizeBehavior="preserve-pixel-size"
        className="flex min-w-0 flex-col overflow-hidden"
      >
        {leftRail}
      </Panel>

      <Separator
        disabled={hideLeft}
        className={hideLeft ? "pointer-events-none w-0 shrink-0" : "gwire-resize-handle"}
      />

      <Panel
        id="center-workspace"
        minSize="320px"
        groupResizeBehavior="preserve-relative-size"
        className="flex min-w-0 flex-col overflow-hidden"
      >
        {center}
      </Panel>

      <Separator
        disabled={inspectorCollapsed}
        className={inspectorCollapsed ? "pointer-events-none w-0 shrink-0" : "gwire-resize-handle"}
      />

      <Panel
        id="right-inspector"
        panelRef={rightPanelRef}
        collapsible
        collapsedSize={0}
        minSize="280px"
        maxSize="75%"
        defaultSize={inspectorCollapsed ? 0 : `${inspectorWidth}px`}
        groupResizeBehavior="preserve-pixel-size"
        className="flex min-w-0 flex-col overflow-hidden"
      >
        {inspector}
      </Panel>
    </Group>
  );
}
