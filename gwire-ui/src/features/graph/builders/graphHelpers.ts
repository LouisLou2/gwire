import { moduleNamespaceChain, namespaceNodeId } from "@/lib/entityIds";
import { EDGE_TYPES, type EdgeType } from "@/types";

export interface GraphHoverData {
  shortName: string;
  badge: string;
  fullPath: string;
  metrics: Array<{ label: string; value: string | number }>;
}

export function truncateLabel(value: string, maxLen = 28): string {
  if (value.length <= maxLen) return value;
  return `${value.slice(0, maxLen - 1)}…`;
}

export function stripModulePrefix(taskPath: string, modulePath: string): string {
  const prefix = modulePath === ":" ? ":" : `${modulePath}:`;
  return taskPath.startsWith(prefix) ? taskPath.slice(prefix.length) : taskPath;
}

export function edgePriority(edgeType: EdgeType): number {
  switch (edgeType) {
    case EDGE_TYPES.TRANSFORM_BRIDGE:
      return 5;
    case EDGE_TYPES.ARTIFACT_BRIDGE:
      return 4;
    case EDGE_TYPES.EXPLICIT_DEPENDS:
      return 3;
    case EDGE_TYPES.ORDERING_ONLY:
      return 2;
    case EDGE_TYPES.FINALIZER:
      return 1;
  }
}

export function buildNamespaceHierarchy(
  modulePaths: readonly string[],
  collapsedNamespaces: readonly string[]
) {
  const collapsedSet = new Set(collapsedNamespaces);
  const membersByNs = new Map<string, string[]>();
  for (const modPath of modulePaths) {
    for (const ns of moduleNamespaceChain(modPath)) {
      const list = membersByNs.get(ns) ?? [];
      list.push(modPath);
      membersByNs.set(ns, list);
    }
  }

  // Keep namespaces with >= 2 modules and skip redundant nested wrappers identical to their parent.
  const nsParentMap = new Map<string, string | null>();
  const availableSet = new Set<string>();
  const sortedCandidates = Array.from(membersByNs.keys()).sort(
    (a, b) => a.length - b.length || a.localeCompare(b)
  );
  for (const ns of sortedCandidates) {
    const count = membersByNs.get(ns)?.length ?? 0;
    if (count < 2) continue;
    const parentChain = moduleNamespaceChain(ns);
    let nearestActiveParent: string | null = null;
    for (let i = parentChain.length - 1; i >= 0; i--) {
      if (availableSet.has(parentChain[i])) {
        nearestActiveParent = parentChain[i];
        break;
      }
    }
    if (nearestActiveParent && (membersByNs.get(nearestActiveParent)?.length ?? 0) === count) {
      continue;
    }
    availableSet.add(ns);
    nsParentMap.set(ns, nearestActiveParent);
  }

  const availableNamespaces = Array.from(availableSet).sort();
  const hiddenNs = new Set<string>();
  const collapseMap = new Map<string, string>();
  for (const ns of availableNamespaces) {
    if (moduleNamespaceChain(ns).some((p) => availableSet.has(p) && collapsedSet.has(p))) {
      hiddenNs.add(ns);
      continue;
    }
    if (collapsedSet.has(ns)) {
      const nsId = namespaceNodeId(ns);
      for (const m of membersByNs.get(ns) ?? []) {
        if (!collapseMap.has(m)) collapseMap.set(m, nsId);
      }
    }
  }

  const directParentNsOf = (modPath: string): string | undefined => {
    const chain = moduleNamespaceChain(modPath);
    for (let i = chain.length - 1; i >= 0; i--) {
      if (availableSet.has(chain[i]) && !hiddenNs.has(chain[i])) return chain[i];
    }
    return undefined;
  };

  return {
    availableNamespaces,
    collapsedSet,
    membersByNs,
    nsParentMap,
    hiddenNs,
    collapseMap,
    directParentNsOf
  };
}
