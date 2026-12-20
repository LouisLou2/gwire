import type cytoscape from "cytoscape";
import { moduleEdgeId, namespaceEdgeId, namespaceNodeId } from "@/lib/entityIds";
import {
  CY_EDGE_KINDS,
  CY_NODE_KINDS,
  GRAPH_VIEW_LEVELS,
  type SubgraphMetrics,
  type UiSnapshotPayload
} from "@/types";
import { CY_CLASSES, CY_DATA_KEYS } from "../theme/cyClasses";
import {
  computeEdgeWidth,
  makeGraphEdgeElement,
  makeModuleNodeElement,
  type BuiltTabGraph
} from "./graphAssembly";
import { buildNamespaceHierarchy, truncateLabel, type GraphHoverData } from "./graphHelpers";
import { measureNodeCard } from "./measureNode";

export type { BuiltTabGraph };

export interface ModulesTabMetrics extends SubgraphMetrics {
  hiddenNonMainModulePairs: number;
  availableNamespaces: string[];
}

export function buildModulesTabGraph(
  payload: UiSnapshotPayload,
  hideTransitiveEdges: boolean,
  collapsedNamespaces: readonly string[],
  fontScale: number
): BuiltTabGraph<ModulesTabMetrics> {
  const modules = payload.modules.modules;
  const hierarchy = buildNamespaceHierarchy(
    modules.map((m) => m.module),
    collapsedNamespaces
  );

  const renderedNodeIds = new Set<string>();
  const elements: cytoscape.ElementDefinition[] = [];

  for (const ns of hierarchy.availableNamespaces) {
    if (hierarchy.hiddenNs.has(ns)) continue;
    const nsId = namespaceNodeId(ns);
    const parentNs = hierarchy.nsParentMap.get(ns);
    const parentId = parentNs ? namespaceNodeId(parentNs) : undefined;
    const count = hierarchy.membersByNs.get(ns)?.length ?? 0;

    if (hierarchy.collapsedSet.has(ns)) {
      const label = `${ns} (${count})`;
      const size = measureNodeCard({ label, fontScale, badgeCount: 1 });
      renderedNodeIds.add(nsId);
      elements.push({
        classes: CY_CLASSES.NAMESPACE_COLLAPSED,
        data: {
          [CY_DATA_KEYS.ID]: nsId,
          [CY_DATA_KEYS.KIND]: CY_NODE_KINDS.NAMESPACE,
          [CY_DATA_KEYS.NAMESPACE]: ns,
          [CY_DATA_KEYS.IS_COLLAPSED_NS]: true,
          [CY_DATA_KEYS.LABEL]: label,
          [CY_DATA_KEYS.CARD_WIDTH]: size.width,
          [CY_DATA_KEYS.CARD_HEIGHT]: size.height,
          ...(parentId ? { [CY_DATA_KEYS.PARENT]: parentId } : {}),
          [CY_DATA_KEYS.HOVER_CARD]: {
            shortName: ns,
            badge: "NAMESPACE",
            fullPath: `Double-click to expand ${count} modules`,
            metrics: [{ label: "Modules", value: count }]
          } satisfies GraphHoverData
        }
      });
    } else {
      elements.push({
        data: {
          [CY_DATA_KEYS.ID]: nsId,
          [CY_DATA_KEYS.KIND]: CY_NODE_KINDS.NAMESPACE,
          [CY_DATA_KEYS.NAMESPACE]: ns,
          [CY_DATA_KEYS.IS_COLLAPSED_NS]: false,
          [CY_DATA_KEYS.LABEL]: `${ns} (${count})`,
          ...(parentId ? { [CY_DATA_KEYS.PARENT]: parentId } : {}),
          [CY_DATA_KEYS.HOVER_CARD]: {
            shortName: ns,
            badge: "NAMESPACE",
            fullPath: `Double-click header or right-click to collapse ${count} modules`,
            metrics: [{ label: "Modules", value: count }]
          } satisfies GraphHoverData
        }
      });
    }
  }

  for (const mod of modules) {
    if (hierarchy.collapseMap.has(mod.module)) continue;
    renderedNodeIds.add(mod.module);
    const directParentNs = hierarchy.directParentNsOf(mod.module);
    const entryRootCount = mod.entryRoots?.length ?? 0;
    const exportedSurface = mod.exportedSurface ?? 0;
    elements.push(
      makeModuleNodeElement({
        modulePath: mod.module,
        label: mod.module === ":" ? "(root)" : truncateLabel(mod.module, 28),
        fontScale,
        badgeCount: 0,
        parent: directParentNs ? namespaceNodeId(directParentNs) : undefined,
        hoverCard: {
          shortName: mod.module === ":" ? "(root)" : mod.module,
          badge: entryRootCount > 0 ? "ENTRY MODULE" : "MODULE",
          fullPath: payload.snapshot.rootProject,
          metrics: [
            { label: "Tasks", value: mod.taskCount },
            { label: "Fan-In", value: mod.fanInModules },
            { label: "Fan-Out", value: mod.fanOutModules },
            ...(entryRootCount > 0 ? [{ label: "Entry Roots", value: entryRootCount }] : []),
            ...(exportedSurface > 0 ? [{ label: "Exported", value: exportedSurface }] : [])
          ]
        },
        extraData: {
          [CY_DATA_KEYS.ENTRY_ROOT_COUNT]: entryRootCount,
          [CY_DATA_KEYS.EXPORTED_SURFACE]: exportedSurface,
          [CY_DATA_KEYS.FAN_IN_MODULES]: mod.fanInModules
        }
      })
    );
  }

  let hiddenTransitiveEdges = 0;
  let renderedEdges = 0;
  const aggregatedPairs = new Map<
    string,
    { source: string; target: string; taskEdges: number; pairCount: number; direct: boolean }
  >();

  for (const coupling of payload.modules.couplings) {
    if (hideTransitiveEdges && !coupling.isDirect) {
      hiddenTransitiveEdges += 1;
      continue;
    }
    const mappedSource = hierarchy.collapseMap.get(coupling.fromModule) ?? coupling.fromModule;
    const mappedTarget = hierarchy.collapseMap.get(coupling.toModule) ?? coupling.toModule;
    if (mappedSource === mappedTarget) continue;

    if (mappedSource === coupling.fromModule && mappedTarget === coupling.toModule) {
      renderedEdges += 1;
      elements.push(
        makeGraphEdgeElement({
          id: moduleEdgeId(coupling.fromModule, coupling.toModule),
          kind: CY_EDGE_KINDS.MODULE,
          source: coupling.fromModule,
          target: coupling.toModule,
          edgeWidth: computeEdgeWidth(coupling.taskEdgeCount, 4.0, 1.3),
          edgeLabel: `${coupling.taskEdgeCount}`,
          hoverCard: {
            shortName: `${coupling.fromModule} -> ${coupling.toModule}`,
            badge: coupling.isDirect ? "DIRECT" : "TRANSITIVE",
            fullPath: coupling.isDirect
              ? coupling.primaryConfigs.join(", ") || "-"
              : `via ${coupling.transitiveVia.join(" -> ")}`,
            metrics: [
              { label: "Edges", value: coupling.taskEdgeCount },
              { label: "Observed", value: coupling.observedEdgeCount },
              { label: "Inferred", value: coupling.inferredEdgeCount }
            ]
          },
          extraData: { [CY_DATA_KEYS.IS_DIRECT]: coupling.isDirect, [CY_DATA_KEYS.COUPLING]: coupling }
        })
      );
    } else {
      const key = `${mappedSource}->${mappedTarget}`;
      const existing = aggregatedPairs.get(key);
      if (existing) {
        existing.taskEdges += coupling.taskEdgeCount;
        existing.pairCount += 1;
        existing.direct = existing.direct || coupling.isDirect;
      } else {
        aggregatedPairs.set(key, {
          source: mappedSource,
          target: mappedTarget,
          taskEdges: coupling.taskEdgeCount,
          pairCount: 1,
          direct: coupling.isDirect
        });
      }
    }
  }

  for (const agg of aggregatedPairs.values()) {
    renderedEdges += 1;
    elements.push(
      makeGraphEdgeElement({
        id: namespaceEdgeId(agg.source, agg.target),
        kind: CY_EDGE_KINDS.NAMESPACE,
        source: agg.source,
        target: agg.target,
        edgeWidth: computeEdgeWidth(agg.taskEdges, 4.2, 1.5),
        showEdgeLabel: true,
        edgeLabel: `${agg.pairCount}`,
        hoverCard: {
          shortName: `${agg.source} -> ${agg.target}`,
          badge: "NAMESPACE LINK",
          fullPath: "Aggregated couplings across collapsed namespace",
          metrics: [
            { label: "Module Pairs", value: agg.pairCount },
            { label: "Task Edges", value: agg.taskEdges }
          ]
        },
        extraData: { [CY_DATA_KEYS.IS_DIRECT]: agg.direct }
      })
    );
  }

  return {
    elements,
    renderedNodeIds,
    metrics: {
      level: GRAPH_VIEW_LEVELS.MODULES,
      internalNodes: modules.length,
      externalStubs: 0,
      externalTasks: 0,
      edges: renderedEdges,
      hiddenTransitiveEdges,
      hiddenNonMainModulePairs: payload.modules.hiddenNonMainModulePairs ?? 0,
      availableNamespaces: hierarchy.availableNamespaces
    }
  };
}
