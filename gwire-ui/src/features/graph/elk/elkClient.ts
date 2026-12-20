import type cytoscape from "cytoscape";
import type { LayoutDirection } from "@/types";
import {
  buildElkInputGraph,
  computeCytoscapeSegments,
  type ElkLayoutResult,
  type ElkSegmentGeometry
} from "./elkGraphBuilder";
import type { ElkWorkerRequest, ElkWorkerResponse } from "./elkLayout.worker";

export {
  applyElkLayoutResult,
  applyFallbackGridLayout,
  type ElkLayoutResult,
  type ElkSegmentGeometry
} from "./elkGraphBuilder";

interface PendingJob {
  tabId: string;
  layoutJobId: number;
  srcTargetByEdgeId: Map<string, { source: string; target: string }>;
  resolve: (result: ElkLayoutResult) => void;
  reject: (err: Error) => void;
}

let workerInstance: Worker | null = null;
let jobCounter = 0;
const latestJobByTab = new Map<string, number>();
const pendingJobs = new Map<number, PendingJob>();

function getWorker(): Worker {
  if (workerInstance) return workerInstance;
  workerInstance = new Worker(new URL("./elkLayout.worker.ts", import.meta.url), {
    type: "module"
  });
  workerInstance.onmessage = (event: MessageEvent<ElkWorkerResponse>) => {
    const msg = event.data;
    const job = pendingJobs.get(msg.layoutJobId);
    if (!job) return;
    pendingJobs.delete(msg.layoutJobId);

    if (latestJobByTab.get(msg.tabId) !== msg.layoutJobId) return;
    if (!msg.ok) {
      job.reject(new Error(msg.error));
      return;
    }

    const segmentsByEdgeId: Record<string, ElkSegmentGeometry> = {};
    for (const [edgeId, pair] of job.srcTargetByEdgeId.entries()) {
      const srcPos = msg.positions[pair.source];
      const tgtPos = msg.positions[pair.target];
      const bendPoints = msg.edgeBendPoints[edgeId] ?? [];
      segmentsByEdgeId[edgeId] =
        !srcPos || !tgtPos
          ? { curveStyle: "straight", distances: [], weights: [] }
          : computeCytoscapeSegments(srcPos, tgtPos, bendPoints);
    }

    job.resolve({ positions: msg.positions, segmentsByEdgeId });
  };
  workerInstance.onerror = (err) => {
    for (const [jobId, job] of pendingJobs.entries()) {
      pendingJobs.delete(jobId);
      job.reject(new Error(err.message || "ELK worker failed"));
    }
  };
  return workerInstance;
}

export function cancelTabLayout(tabId: string): void {
  jobCounter += 1;
  latestJobByTab.set(tabId, jobCounter);
}

export function runElkLayout(
  tabId: string,
  elements: cytoscape.ElementDefinition[],
  layoutDirection: LayoutDirection,
  fontScale: number,
  isFocusPath = false
): Promise<ElkLayoutResult | null> {
  if (elements.length === 0) {
    return Promise.resolve({ positions: {}, segmentsByEdgeId: {} });
  }

  jobCounter += 1;
  const layoutJobId = jobCounter;
  latestJobByTab.set(tabId, layoutJobId);

  const { graph, srcTargetByEdgeId } = buildElkInputGraph(elements, layoutDirection, fontScale, isFocusPath);
  const worker = getWorker();

  return new Promise((resolve, reject) => {
    pendingJobs.set(layoutJobId, {
      tabId,
      layoutJobId,
      srcTargetByEdgeId,
      resolve: (res) => resolve(latestJobByTab.get(tabId) === layoutJobId ? res : null),
      reject
    });
    const req: ElkWorkerRequest = { tabId, layoutJobId, graph };
    worker.postMessage(req);
  });
}
