export const TASK_OUTCOMES = {
  EXECUTED: "EXECUTED",
  FROM_CACHE: "FROM_CACHE",
  UP_TO_DATE: "UP_TO_DATE",
  NO_SOURCE: "NO_SOURCE",
  SKIPPED: "SKIPPED",
  FAILED: "FAILED"
} as const;
export type TaskOutcome = (typeof TASK_OUTCOMES)[keyof typeof TASK_OUTCOMES];

export const CONFIGURATION_CACHE_OUTCOMES = {
  HIT: "HIT",
  MISS: "MISS",
  DISABLED: "DISABLED",
  UNKNOWN: "UNKNOWN"
} as const;
export type ConfigurationCacheOutcome =
  (typeof CONFIGURATION_CACHE_OUTCOMES)[keyof typeof CONFIGURATION_CACHE_OUTCOMES];

export const SNAPSHOT_MATCH_KINDS = {
  EXPLICIT: "EXPLICIT",
  LATEST_REQUEST_MATCH: "LATEST_REQUEST_MATCH",
  NONE: "NONE"
} as const;
export type SnapshotMatchKind =
  (typeof SNAPSHOT_MATCH_KINDS)[keyof typeof SNAPSHOT_MATCH_KINDS];

export const TRACE_JOIN_STATUSES = {
  AVAILABLE: "AVAILABLE",
  PARTIAL_JOIN: "PARTIAL_JOIN",
  UNAVAILABLE: "UNAVAILABLE"
} as const;
export type TraceJoinStatus = (typeof TRACE_JOIN_STATUSES)[keyof typeof TRACE_JOIN_STATUSES];

export const CACHE_MISS_CLASSIFICATIONS = {
  ROOT_CAUSE: "ROOT_CAUSE",
  CASCADING_MISS: "CASCADING_MISS",
  UNATTRIBUTED: "UNATTRIBUTED"
} as const;
export type CacheMissClassification =
  (typeof CACHE_MISS_CLASSIFICATIONS)[keyof typeof CACHE_MISS_CLASSIFICATIONS];

export const REASON_KINDS = {
  INPUT_PROPERTY_CHANGED: "INPUT_PROPERTY_CHANGED",
  INPUT_FILE_CHANGED: "INPUT_FILE_CHANGED",
  OUTPUT_CHANGED: "OUTPUT_CHANGED",
  RERUN_TASKS: "RERUN_TASKS",
  NO_HISTORY: "NO_HISTORY",
  NOT_CACHEABLE: "NOT_CACHEABLE",
  IMPLEMENTATION_CHANGED: "IMPLEMENTATION_CHANGED",
  OTHER: "OTHER"
} as const;
export type ReasonKind = (typeof REASON_KINDS)[keyof typeof REASON_KINDS];

export interface TraceMetadata {
  traceId: string;
  snapshotId?: string | null;
  snapshotMatchKind: SnapshotMatchKind;
  configHash?: string | null;
  rootProject: string;
  recordedAt: string;
  requestedTasks: string[];
  flags: string[];
  wallClockMs: number;
  buildStartEpochMs: number;
  buildEndEpochMs: number;
  configurationCache: ConfigurationCacheOutcome;
  configurationCacheDetail?: string | null;
  gradleVersion?: string | null;
  gitBranch?: string | null;
  gitShortSha?: string | null;
  succeeded: boolean;
  failureSummary?: string | null;
}

export interface TaskExecutionSpan {
  taskPath: string;
  modulePath: string;
  startEpochMs: number;
  endEpochMs: number;
  durationMs: number;
  outcome: TaskOutcome;
  isIncremental: boolean;
  executionReasons: string[];
  failureMessage?: string | null;
}

export interface TransformExecutionSpan {
  transformerName: string;
  subjectName: string;
  startEpochMs: number;
  endEpochMs: number;
  durationMs: number;
  succeeded: boolean;
}

export interface ProjectConfigSpan {
  projectPath: string;
  startEpochMs: number;
  endEpochMs: number;
  durationMs: number;
  succeeded: boolean;
}

export interface DownloadSummary {
  count: number;
  totalBytes: number;
  totalDurationMs: number;
  failedCount: number;
}

export interface ExecutionTrace {
  traceSchemaVersion: number;
  metadata: TraceMetadata;
  tasks: TaskExecutionSpan[];
  transforms: TransformExecutionSpan[];
  projectConfigs: ProjectConfigSpan[];
  downloads: DownloadSummary;
}

export interface TraceListEntry {
  traceId: string;
  snapshotId?: string | null;
  snapshotMatchKind: SnapshotMatchKind;
  configHash?: string | null;
  rootProject: string;
  recordedAt: string;
  requestedTasks: string[];
  wallClockMs: number;
  configurationCache: ConfigurationCacheOutcome;
  succeeded: boolean;
  executedCount: number;
  fromCacheCount: number;
  upToDateCount: number;
  noSourceCount: number;
  skippedCount: number;
  failedCount: number;
  gitBranch?: string | null;
  gitShortSha?: string | null;
}

export interface UiTracesPayload {
  activeSnapshotHash: string;
  traces: TraceListEntry[];
}

export interface CriticalPathNode {
  taskPath: string;
  modulePath: string;
  outcome: TaskOutcome;
  durationMs: number;
  startEpochMs: number;
  endEpochMs: number;
  cumulativeMs: number;
}

export interface RuntimeCriticalPathReport {
  status: TraceJoinStatus;
  reason?: string | null;
  wallClockMs: number;
  criticalPathMs?: number | null;
  totalTaskWorkMs: number;
  parallelismFactor: number;
  criticalPathSharePct?: number | null;
  matchedTraceTasks: number;
  unmatchedTraceTasks: string[];
  nodes: CriticalPathNode[];
}

export interface TaskMissAttribution {
  taskPath: string;
  modulePath: string;
  outcome: TaskOutcome;
  durationMs: number;
  isIncremental: boolean;
  classification: CacheMissClassification;
  directExecutedUpstreams: string[];
  attributedRootCauses: string[];
  executionReasons: string[];
}

export interface RootCauseSummary {
  taskPath: string;
  modulePath: string;
  outcome: TaskOutcome;
  selfDurationMs: number;
  isIncremental: boolean;
  primaryReasonKind: ReasonKind;
  primaryReasonKey: string;
  executionReasons: string[];
  downstreamTaskCount: number;
  exclusiveDownstreamTaskCount: number;
  sharedDownstreamTaskCount: number;
  downstreamWorkMs: number;
  cascadingWorkMs: number;
  cascadingWallSpanMs: number;
  sampleDownstreamTasks: string[];
}

export interface ReasonGroupSummary {
  kind: ReasonKind;
  propertyKey: string;
  taskCount: number;
  totalWorkMs: number;
  sampleTasks: string[];
  sampleDetail: string;
}

export interface NonIncrementalCompile {
  taskPath: string;
  modulePath: string;
  taskType?: string | null;
  durationMs: number;
  classification: CacheMissClassification;
  executionReasons: string[];
}

export interface CacheDoctorReport {
  traceId: string;
  joinStatus: TraceJoinStatus;
  configurationCache: ConfigurationCacheOutcome;
  succeeded: boolean;
  wallClockMs: number;
  totalExecutedWorkMs: number;
  totalTaskCount: number;
  executedCount: number;
  fromCacheCount: number;
  upToDateCount: number;
  noSourceCount: number;
  skippedCount: number;
  failedCount: number;
  sharedDownstreamTasks: number;
  unmatchedTraceTasks?: string[];
  unmatchedExecutedTasks: string[];
  rootCauses: RootCauseSummary[];
  cascadingMisses: TaskMissAttribution[];
  unattributedExecuted: TaskMissAttribution[];
  reasonGroups: ReasonGroupSummary[];
  nonIncrementalCompiles: NonIncrementalCompile[];
}
