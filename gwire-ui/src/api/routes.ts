import type { BlastGranularity } from "@/types";

export const API_ROUTES = {
  SNAPSHOT: "/api/snapshot",
  SNAPSHOTS: "/api/snapshots",
  SNAPSHOT_ACTIVE: "/api/snapshots/active",
  STATUS: "/api/status",
  REFRESH: "/api/refresh",
  PREFS: "/api/prefs",
  PATH: "/api/path",
  BLAST_RADIUS: "/api/blast-radius",
  EXPLAIN: "/api/explain",
  SOURCE_LOCATION: "/api/source-location",
  HEALTH: "/api/health",
  DIFF: "/api/diff",
  TRACES: "/api/traces"
} as const;

export function buildPathUrl(from: string | null | undefined, to: string, all = false): string {
  const params = new URLSearchParams({ to, all: String(all) });
  if (from && from.trim()) {
    params.set("from", from.trim());
  }
  return `${API_ROUTES.PATH}?${params.toString()}`;
}

export function buildBlastRadiusUrl(target: string, granularity?: BlastGranularity): string {
  const params = new URLSearchParams({ target });
  if (granularity) {
    params.set("granularity", granularity);
  }
  return `${API_ROUTES.BLAST_RADIUS}?${params.toString()}`;
}

export function buildExplainUrl(task: string): string {
  const params = new URLSearchParams({ task });
  return `${API_ROUTES.EXPLAIN}?${params.toString()}`;
}

export function buildSourceLocationUrl(fromModule: string, toModule: string): string {
  const params = new URLSearchParams({ fromModule, toModule });
  return `${API_ROUTES.SOURCE_LOCATION}?${params.toString()}`;
}

export function buildHealthUrl(opts?: {
  includeAllScopes?: boolean;
  includeLayerObservations?: boolean;
}): string {
  const params = new URLSearchParams();
  if (opts?.includeAllScopes) params.set("includeAllScopes", "true");
  if (opts?.includeLayerObservations) params.set("includeLayerObservations", "true");
  const qs = params.toString();
  return qs ? `${API_ROUTES.HEALTH}?${qs}` : API_ROUTES.HEALTH;
}

export function buildDiffUrl(baselineId: string): string {
  const params = new URLSearchParams({ baseline: baselineId });
  return `${API_ROUTES.DIFF}?${params.toString()}`;
}

export function buildTracesUrl(snapshotId?: string): string {
  if (!snapshotId?.trim()) return API_ROUTES.TRACES;
  const params = new URLSearchParams({ snapshotId: snapshotId.trim() });
  return `${API_ROUTES.TRACES}?${params.toString()}`;
}

export function buildTraceDetailUrl(traceId: string): string {
  return `${API_ROUTES.TRACES}/${encodeURIComponent(traceId)}`;
}

export function buildTraceCacheDoctorUrl(traceId: string): string {
  return `${API_ROUTES.TRACES}/${encodeURIComponent(traceId)}/cache-doctor`;
}

export function buildTraceCriticalPathUrl(traceId: string): string {
  return `${API_ROUTES.TRACES}/${encodeURIComponent(traceId)}/critical-path`;
}
