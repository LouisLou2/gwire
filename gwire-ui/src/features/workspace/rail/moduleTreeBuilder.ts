import type { ModuleSummary } from "@/types";

export interface ModuleTreeNode {
  key: string;
  segment: string;
  summary?: ModuleSummary;
  children: ModuleTreeNode[];
}

export function buildModuleTree(modules: ModuleSummary[]): ModuleTreeNode[] {
  const rootMap = new Map<string, ModuleTreeNode>();

  const ensureChild = (
    map: Map<string, ModuleTreeNode>,
    key: string,
    segment: string
  ): ModuleTreeNode => {
    let node = map.get(segment);
    if (!node) {
      node = { key, segment, children: [] };
      map.set(segment, node);
    }
    return node;
  };

  for (const mod of modules) {
    if (mod.module === ":") {
      const node = ensureChild(rootMap, ":", "(root)");
      node.summary = mod;
      continue;
    }
    const segs = mod.module.replace(/^:/, "").split(":").filter(Boolean);
    let currentMap = rootMap;
    let builtPath = "";
    for (let i = 0; i < segs.length; i++) {
      builtPath += `:${segs[i]}`;
      const node = ensureChild(currentMap, builtPath, segs[i]);
      if (i === segs.length - 1) {
        node.summary = mod;
      }
      const childMap = new Map(node.children.map((c) => [c.segment, c]));
      if (i < segs.length - 1) {
        const nextSeg = segs[i + 1];
        if (!childMap.has(nextSeg)) {
          const nextNode: ModuleTreeNode = {
            key: `${builtPath}:${nextSeg}`,
            segment: nextSeg,
            children: []
          };
          node.children.push(nextNode);
          childMap.set(nextSeg, nextNode);
        }
      }
      currentMap = childMap;
    }
  }

  const sortNodes = (nodes: ModuleTreeNode[]): ModuleTreeNode[] =>
    nodes
      .sort((a, b) => a.segment.localeCompare(b.segment))
      .map((n) => ({ ...n, children: sortNodes(n.children) }));

  return sortNodes(Array.from(rootMap.values()));
}
