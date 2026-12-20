import { useMemo } from "react";
import { buildModuleDiffGraph, buildModuleTaskDiffGraph } from "@/features/graph/builders/diffGraphBuilder";
import { emptyTabGraph } from "@/features/graph/builders/graphAssembly";
import { buildModulesTabGraph } from "../builders/modulesGraphBuilder";
import { buildModuleTasksTabGraph } from "../builders/moduleTasksGraphBuilder";
import { buildWhyPathGraph } from "../builders/whyPathGraphBuilder";
import { buildBlastRadiusGraph } from "../builders/blastGraphBuilder";
import { type DocumentTabInstance } from "@/store/tabsStore";
import { BLAST_GRANULARITIES, DOCUMENT_TAB_KINDS, type UiSnapshotPayload } from "@/types";

export function useActiveTabGraph(
  payload: UiSnapshotPayload | null,
  activeTab: DocumentTabInstance | undefined,
  fontScale: number
) {
  const tabId = activeTab?.id;
  const kind = activeTab?.kind;
  const modulePath = activeTab?.modulePath;
  const diffData = activeTab?.diffData;
  const diffDrillModule = activeTab?.diffDrillModule;
  const pathData = activeTab?.pathData;
  const blastData = activeTab?.blastData;
  const blastGranularity = activeTab?.blastGranularity;
  const f = activeTab?.filters;
  const hideTransitiveEdges = f?.hideTransitiveEdges ?? true;
  const collapsedNamespaces = f?.collapsedNamespaces;
  const externalNodeMode = f?.externalNodeMode ?? "stubs";
  const showLifecycleAnchors = f?.showLifecycleAnchors ?? false;
  const hideUnchanged = f?.hideUnchanged ?? true;
  const layoutDirection = f?.layoutDirection ?? "LR";
  const nsKey = collapsedNamespaces?.join(",") ?? "";

  // Only topology-affecting tab fields participate here so selection/hover/viewport/expand
  // state changes never trigger ELK relayouts.
  const builtGraph = useMemo(() => {
    if (!payload || !tabId || !kind) return null;
    if (kind === DOCUMENT_TAB_KINDS.DIFF) {
      if (!diffData) return emptyTabGraph();
      return diffDrillModule
        ? buildModuleTaskDiffGraph(payload, diffData, diffDrillModule, hideUnchanged, fontScale)
        : buildModuleDiffGraph(payload, diffData, hideUnchanged, fontScale);
    }
    if (kind === DOCUMENT_TAB_KINDS.WHY_PATH) {
      return pathData ? buildWhyPathGraph(payload, pathData, fontScale) : emptyTabGraph();
    }
    if (kind === DOCUMENT_TAB_KINDS.BLAST_RADIUS) {
      return blastData
        ? buildBlastRadiusGraph(payload, blastData, blastGranularity ?? BLAST_GRANULARITIES.MODULE, fontScale)
        : emptyTabGraph();
    }
    if (kind === DOCUMENT_TAB_KINDS.MODULE_TASKS && modulePath) {
      return buildModuleTasksTabGraph(payload, modulePath, externalNodeMode, showLifecycleAnchors, fontScale);
    }
    return buildModulesTabGraph(payload, hideTransitiveEdges, collapsedNamespaces ?? [], fontScale);
  }, [
    payload,
    tabId,
    kind,
    modulePath,
    diffData,
    diffDrillModule,
    pathData,
    blastData,
    blastGranularity,
    hideTransitiveEdges,
    nsKey,
    externalNodeMode,
    showLifecycleAnchors,
    hideUnchanged,
    fontScale
  ]);

  const layoutKey = useMemo(() => {
    if (!payload || !tabId || !kind) return "empty";
    switch (kind) {
      case DOCUMENT_TAB_KINDS.DIFF:
        return `${payload.snapshotHash}:${tabId}:${diffDrillModule ?? "all"}:${hideUnchanged}:${layoutDirection}:${Boolean(diffData)}`;
      case DOCUMENT_TAB_KINDS.WHY_PATH:
        return `${payload.snapshotHash}:${tabId}:${Boolean(pathData)}:${pathData?.paths.length ?? 0}:${layoutDirection}`;
      case DOCUMENT_TAB_KINDS.BLAST_RADIUS:
        return `${payload.snapshotHash}:${tabId}:${blastGranularity ?? "module"}:${Boolean(blastData)}:${layoutDirection}`;
      case DOCUMENT_TAB_KINDS.MODULE_TASKS:
        return `${payload.snapshotHash}:${tabId}:${externalNodeMode}:${showLifecycleAnchors}:${layoutDirection}`;
      default:
        return `${payload.snapshotHash}:${tabId}:${hideTransitiveEdges}:${layoutDirection}:${nsKey}`;
    }
  }, [
    payload,
    tabId,
    kind,
    diffDrillModule,
    hideUnchanged,
    layoutDirection,
    diffData,
    pathData,
    blastGranularity,
    blastData,
    externalNodeMode,
    showLifecycleAnchors,
    hideTransitiveEdges,
    nsKey
  ]);

  return { builtGraph, layoutKey };
}
