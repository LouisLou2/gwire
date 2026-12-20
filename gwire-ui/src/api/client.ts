import {
  API_ROUTES,
  buildBlastRadiusUrl,
  buildDiffUrl,
  buildExplainUrl,
  buildHealthUrl,
  buildPathUrl,
  buildSourceLocationUrl,
  buildTraceCacheDoctorUrl,
  buildTraceCriticalPathUrl,
  buildTraceDetailUrl,
  buildTracesUrl
} from "./routes";
import type {
  BlastGranularity,
  BlastRadiusResult,
  CacheDoctorReport,
  ExecutionTrace,
  GraphDiff,
  HealthReport,
  NodeExplanation,
  PathQueryResult,
  RuntimeCriticalPathReport,
  SourceLocationResult,
  UiPreferences,
  UiSnapshotPayload,
  UiSnapshotsPayload,
  UiStatusPayload,
  UiTracesPayload
} from "@/types";

function extractToken(): string {
  const match = window.location.pathname.match(/^\/ui\/([^/]+)/);
  return match ? match[1] : "";
}

async function apiFetch<T>(path: string, init?: RequestInit): Promise<T> {
  const token = extractToken();
  const response = await fetch(path, {
    ...init,
    headers: {
      ...(init?.headers ?? {}),
      "X-Gwire-Token": token
    }
  });

  const text = await response.text();
  const parsed = text
    ? (JSON.parse(text) as T & { error?: string })
    : ({} as T & { error?: string });
  if (!response.ok) {
    throw new Error(parsed.error || `HTTP ${response.status}`);
  }
  return parsed;
}

export function fetchSnapshot(signal?: AbortSignal): Promise<UiSnapshotPayload> {
  return apiFetch<UiSnapshotPayload>(API_ROUTES.SNAPSHOT, { signal });
}

export function fetchSnapshots(signal?: AbortSignal): Promise<UiSnapshotsPayload> {
  return apiFetch<UiSnapshotsPayload>(API_ROUTES.SNAPSHOTS, { signal });
}

export function activateSnapshot(id: string, signal?: AbortSignal): Promise<UiSnapshotPayload> {
  return apiFetch<UiSnapshotPayload>(API_ROUTES.SNAPSHOT_ACTIVE, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ id }),
    signal
  });
}

export function fetchStatus(signal?: AbortSignal): Promise<UiStatusPayload> {
  return apiFetch<UiStatusPayload>(API_ROUTES.STATUS, { signal });
}

export function refreshSnapshot(signal?: AbortSignal): Promise<UiSnapshotPayload> {
  return apiFetch<UiSnapshotPayload>(API_ROUTES.REFRESH, { method: "POST", signal });
}

export function fetchPrefs(signal?: AbortSignal): Promise<UiPreferences> {
  return apiFetch<UiPreferences>(API_ROUTES.PREFS, { signal });
}

export function savePrefs(prefs: UiPreferences): Promise<UiPreferences> {
  return apiFetch<UiPreferences>(API_ROUTES.PREFS, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(prefs)
  });
}

export function fetchPath(
  from: string | null | undefined,
  to: string,
  all = false,
  signal?: AbortSignal
): Promise<PathQueryResult> {
  return apiFetch<PathQueryResult>(buildPathUrl(from, to, all), { signal });
}

export function fetchBlastRadius(
  target: string,
  granularity?: BlastGranularity,
  signal?: AbortSignal
): Promise<BlastRadiusResult> {
  return apiFetch<BlastRadiusResult>(buildBlastRadiusUrl(target, granularity), { signal });
}

export function fetchExplain(task: string, signal?: AbortSignal): Promise<NodeExplanation> {
  return apiFetch<NodeExplanation>(buildExplainUrl(task), { signal });
}

export function fetchSourceLocation(
  fromModule: string,
  toModule: string,
  signal?: AbortSignal
): Promise<SourceLocationResult> {
  return apiFetch<SourceLocationResult>(buildSourceLocationUrl(fromModule, toModule), { signal });
}

export function fetchHealth(
  optsOrSignal?:
    | { includeAllScopes?: boolean; includeLayerObservations?: boolean }
    | AbortSignal,
  maybeSignal?: AbortSignal
): Promise<HealthReport> {
  if (optsOrSignal instanceof AbortSignal) {
    return apiFetch<HealthReport>(API_ROUTES.HEALTH, { signal: optsOrSignal });
  }
  return apiFetch<HealthReport>(buildHealthUrl(optsOrSignal), { signal: maybeSignal });
}

export function fetchDiff(baselineId: string, signal?: AbortSignal): Promise<GraphDiff> {
  return apiFetch<GraphDiff>(buildDiffUrl(baselineId), { signal });
}

export function fetchTraces(snapshotId?: string, signal?: AbortSignal): Promise<UiTracesPayload> {
  return apiFetch<UiTracesPayload>(buildTracesUrl(snapshotId), { signal });
}

export function fetchTraceDetail(traceId: string, signal?: AbortSignal): Promise<ExecutionTrace> {
  return apiFetch<ExecutionTrace>(buildTraceDetailUrl(traceId), { signal });
}

export function fetchTraceCacheDoctor(
  traceId: string,
  signal?: AbortSignal
): Promise<CacheDoctorReport> {
  return apiFetch<CacheDoctorReport>(buildTraceCacheDoctorUrl(traceId), { signal });
}

export function fetchTraceCriticalPath(
  traceId: string,
  signal?: AbortSignal
): Promise<RuntimeCriticalPathReport> {
  return apiFetch<RuntimeCriticalPathReport>(buildTraceCriticalPathUrl(traceId), { signal });
}
