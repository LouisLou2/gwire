import ELK from "elkjs/lib/elk.bundled.js";
import type { ElkExtendedEdge, ElkNode, ElkPoint } from "elkjs/lib/elk-api";

export interface ElkWorkerRequest {
  tabId: string;
  layoutJobId: number;
  graph: ElkNode;
}

export interface ElkWorkerSuccessResponse {
  ok: true;
  tabId: string;
  layoutJobId: number;
  positions: Record<string, ElkPoint>;
  edgeBendPoints: Record<string, ElkPoint[]>;
}

export interface ElkWorkerErrorResponse {
  ok: false;
  tabId: string;
  layoutJobId: number;
  error: string;
}

export type ElkWorkerResponse = ElkWorkerSuccessResponse | ElkWorkerErrorResponse;

const elk = new ELK();

function collectOffsetsAndPositions(
  node: ElkNode,
  parentOffsetX: number,
  parentOffsetY: number,
  containerOffsets: Map<string, ElkPoint>,
  positions: Record<string, ElkPoint>
): void {
  const accX = parentOffsetX + (node.x ?? 0);
  const accY = parentOffsetY + (node.y ?? 0);
  containerOffsets.set(node.id, { x: accX, y: accY });

  const children = node.children ?? [];
  if (children.length === 0) {
    if (node.id !== "root") {
      positions[node.id] = {
        x: accX + (node.width ?? 0) / 2,
        y: accY + (node.height ?? 0) / 2
      };
    }
    return;
  }

  for (const child of children) {
    collectOffsetsAndPositions(child, accX, accY, containerOffsets, positions);
  }
}

function collectEdgesRecursive(
  node: ElkNode,
  containerOffsets: Map<string, ElkPoint>,
  edgeBendPoints: Record<string, ElkPoint[]>
): void {
  const ownerEdges: ElkExtendedEdge[] = node.edges ?? [];
  for (const edge of ownerEdges) {
    const containerId = edge.container ?? node.id;
    const offset = containerOffsets.get(containerId) ?? { x: 0, y: 0 };
    const pts: ElkPoint[] = [];
    for (const section of edge.sections ?? []) {
      for (const bp of section.bendPoints ?? []) {
        pts.push({
          x: bp.x + offset.x,
          y: bp.y + offset.y
        });
      }
    }
    edgeBendPoints[edge.id] = pts;
  }

  for (const child of node.children ?? []) {
    collectEdgesRecursive(child, containerOffsets, edgeBendPoints);
  }
}

self.onmessage = async (event: MessageEvent<ElkWorkerRequest>) => {
  const { tabId, layoutJobId, graph } = event.data;
  try {
    const laidOut = await elk.layout(graph);
    const containerOffsets = new Map<string, ElkPoint>();
    const positions: Record<string, ElkPoint> = {};
    const edgeBendPoints: Record<string, ElkPoint[]> = {};

    collectOffsetsAndPositions(laidOut, 0, 0, containerOffsets, positions);
    collectEdgesRecursive(laidOut, containerOffsets, edgeBendPoints);

    const response: ElkWorkerSuccessResponse = {
      ok: true,
      tabId,
      layoutJobId,
      positions,
      edgeBendPoints
    };
    self.postMessage(response);
  } catch (err) {
    const response: ElkWorkerErrorResponse = {
      ok: false,
      tabId,
      layoutJobId,
      error: err instanceof Error ? err.message : String(err)
    };
    self.postMessage(response);
  }
};
