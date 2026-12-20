import type cytoscape from "cytoscape";
import type { ElkExtendedEdge, ElkNode, ElkPoint } from "elkjs/lib/elk-api";
import type { LayoutDirection } from "@/types";
import { CY_CLASSES, CY_DATA_KEYS } from "../theme/cyClasses";

export interface ElkSegmentGeometry {
  curveStyle: "segments" | "straight";
  distances: number[];
  weights: number[];
}

export interface ElkLayoutResult {
  positions: Record<string, ElkPoint>;
  segmentsByEdgeId: Record<string, ElkSegmentGeometry>;
}

/**
 * Converts global orthogonal bendPoints from ELK into Cytoscape `segments` parameters
 * matching Cytoscape's `"edge-distances": "node-position"` coordinate system.
 */
export function computeCytoscapeSegments(
  srcCenter: ElkPoint,
  tgtCenter: ElkPoint,
  globalBendPoints: ElkPoint[]
): ElkSegmentGeometry {
  const dx = tgtCenter.x - srcCenter.x;
  const dy = tgtCenter.y - srcCenter.y;
  const lenSq = dx * dx + dy * dy;
  const len = Math.sqrt(lenSq);

  if (!Number.isFinite(len) || len < 1e-3 || globalBendPoints.length === 0) {
    return { curveStyle: "straight", distances: [], weights: [] };
  }

  const distances: number[] = [];
  const weights: number[] = [];
  let hasSignificantBend = false;

  for (let i = 0; i < globalBendPoints.length; i++) {
    const bp = globalBendPoints[i];
    if (!Number.isFinite(bp.x) || !Number.isFinite(bp.y)) {
      return { curveStyle: "straight", distances: [], weights: [] };
    }
    if (i > 0) {
      const prev = globalBendPoints[i - 1];
      if (Math.hypot(bp.x - prev.x, bp.y - prev.y) < 0.5) continue;
    }
    const relX = bp.x - srcCenter.x;
    const relY = bp.y - srcCenter.y;
    const w = (relX * dx + relY * dy) / lenSq;
    // Matches Cytoscape's vectorNormInverse = (-dy / len, dx / len)
    const d = (relX * -dy + relY * dx) / len;
    if (!Number.isFinite(w) || !Number.isFinite(d) || Math.abs(d) > 2000 || w < -0.5 || w > 1.5) {
      return { curveStyle: "straight", distances: [], weights: [] };
    }
    if (Math.abs(d) >= 1.5) hasSignificantBend = true;
    weights.push(Number(w.toFixed(4)));
    distances.push(Number(d.toFixed(2)));
  }

  if (!hasSignificantBend || distances.length === 0) {
    return { curveStyle: "straight", distances: [], weights: [] };
  }

  return { curveStyle: "segments", distances, weights };
}

export function buildElkInputGraph(
  elements: cytoscape.ElementDefinition[],
  layoutDirection: LayoutDirection,
  fontScale: number,
  isFocusPath = false
): { graph: ElkNode; srcTargetByEdgeId: Map<string, { source: string; target: string }> } {
  const scaleFactor = Math.max(0.8, Math.min(1.5, fontScale / 100));
  const elkNodesById = new Map<string, ElkNode>();
  const parentById = new Map<string, string>();
  const rawEdges: cytoscape.ElementDefinition[] = [];

  for (const el of elements) {
    const data = el.data as Record<string, unknown>;
    const id = String(data[CY_DATA_KEYS.ID] ?? "");
    if (!id) continue;
    if (data[CY_DATA_KEYS.SOURCE] && data[CY_DATA_KEYS.TARGET]) {
      rawEdges.push(el);
      continue;
    }
    const parentId = data[CY_DATA_KEYS.PARENT] ? String(data[CY_DATA_KEYS.PARENT]) : "";
    if (parentId) parentById.set(id, parentId);
    elkNodesById.set(id, {
      id,
      width: Number(data[CY_DATA_KEYS.CARD_WIDTH] ?? 140),
      height: Number(data[CY_DATA_KEYS.CARD_HEIGHT] ?? 36),
      children: []
    });
  }

  const rootChildren: ElkNode[] = [];
  for (const [id, node] of elkNodesById.entries()) {
    const parentId = parentById.get(id);
    const parentNode = parentId ? elkNodesById.get(parentId) : undefined;
    if (parentNode) {
      parentNode.children = parentNode.children ?? [];
      parentNode.children.push(node);
    } else {
      rootChildren.push(node);
    }
  }

  for (const node of elkNodesById.values()) {
    if (node.children && node.children.length > 0) {
      delete node.width;
      delete node.height;
      node.layoutOptions = {
        "elk.padding": "[top=32,left=18,bottom=18,right=18]",
        "elk.spacing.nodeNode": String(Math.round(28 * scaleFactor)),
        "elk.layered.spacing.nodeNodeBetweenLayers": String(Math.round(56 * scaleFactor))
      };
    }
  }

  const elkEdges: ElkExtendedEdge[] = [];
  const srcTargetByEdgeId = new Map<string, { source: string; target: string }>();
  for (const el of rawEdges) {
    const data = el.data as Record<string, unknown>;
    const id = String(data[CY_DATA_KEYS.ID]);
    const source = String(data[CY_DATA_KEYS.SOURCE]);
    const target = String(data[CY_DATA_KEYS.TARGET]);
    if (!elkNodesById.has(source) || !elkNodesById.has(target)) continue;
    elkEdges.push({ id, sources: [source], targets: [target] });
    srcTargetByEdgeId.set(id, { source, target });
  }

  const graph: ElkNode = {
    id: "root",
    layoutOptions: {
      "elk.algorithm": "layered",
      "elk.edgeRouting": "ORTHOGONAL",
      "elk.hierarchyHandling": "INCLUDE_CHILDREN",
      "elk.direction": layoutDirection === "LR" ? "RIGHT" : "DOWN",
      "elk.layered.mergeEdges": "true",
      "elk.layered.crossingMinimization.strategy": "LAYER_SWEEP",
      "elk.spacing.nodeNode": String(Math.round((isFocusPath ? 56 : 32) * scaleFactor)),
      "elk.layered.spacing.nodeNodeBetweenLayers": String(Math.round((isFocusPath ? 128 : 74) * scaleFactor)),
      "elk.layered.spacing.edgeNodeBetweenLayers": String(Math.round((isFocusPath ? 48 : 28) * scaleFactor)),
      "elk.spacing.edgeEdge": String(Math.round((isFocusPath ? 20 : 14) * scaleFactor))
    },
    children: rootChildren,
    edges: elkEdges
  };

  return { graph, srcTargetByEdgeId };
}

export function applyElkLayoutResult(cy: cytoscape.Core, result: ElkLayoutResult): void {
  cy.batch(() => {
    cy.nodes().forEach((node) => {
      if (node.isParent()) return;
      const pos = result.positions[node.id()];
      if (pos && Number.isFinite(pos.x) && Number.isFinite(pos.y)) node.position(pos);
    });
    cy.edges().forEach((edge) => {
      edge.removeClass(CY_CLASSES.DRAGGED_EDGE);
      const seg = result.segmentsByEdgeId[edge.id()];
      if (seg) {
        edge.data(CY_DATA_KEYS.ELK_CURVE_STYLE, seg.curveStyle);
        edge.data(CY_DATA_KEYS.ELK_DISTANCES, seg.distances);
        edge.data(CY_DATA_KEYS.ELK_WEIGHTS, seg.weights);
      } else {
        edge.data(CY_DATA_KEYS.ELK_CURVE_STYLE, "straight");
      }
    });
  });
}

export function applyFallbackGridLayout(cy: cytoscape.Core): void {
  const leafNodes = cy.nodes().filter((n) => !n.isParent());
  const cols = Math.max(1, Math.ceil(Math.sqrt(leafNodes.length)));
  cy.batch(() => {
    leafNodes.forEach((node, idx) => {
      const col = idx % cols;
      const row = Math.floor(idx / cols);
      node.position({ x: col * 240, y: row * 96 });
    });
    cy.edges().forEach((edge) => {
      edge.data(CY_DATA_KEYS.ELK_CURVE_STYLE, "straight");
    });
  });
}
