import type {
  CouplingKind,
  DependencyScope,
  EdgeProvenance,
  EdgeType,
  PluginOwner,
  PluginTier,
  RunCapability,
  TaskRole,
  UnavailableReasonCode
} from "./enums";
import type { ConfigurationCacheOutcome } from "./trace";

export interface CapabilityStatus {
  available: boolean;
  reasonCode?: UnavailableReasonCode | null;
  detail?: string | null;
}

export interface BuildTraceRef {
  traceId: string;
  recordedAt: string;
  requestedTasks: string[];
  wallClockMs: number;
  succeeded: boolean;
  configurationCache: ConfigurationCacheOutcome;
}

export interface CollectorMetadata {
  gradleVersion: string;
  extractorVersion: string;
  flags: string[];
  hooksFired?: boolean;
  gitBranch?: string | null;
  gitShortSha?: string | null;
}

export interface ModuleDependencyEdge {
  fromModule: string;
  toModule: string;
  configName: string;
  scope?: DependencyScope;
}

export interface GraphNode {
  path: string;
  module: string;
  taskType: string;
  inDegree: number;
  outDegree: number;
  taskRole?: TaskRole;
}

export interface GraphEdge {
  from: string;
  to: string;
  type: EdgeType;
  provenance: EdgeProvenance;
  configName?: string | null;
  isCrossModule: boolean;
}

export interface TaskGraphSnapshot {
  schemaVersion: number;
  generatedAt?: string | null;
  collector?: CollectorMetadata | null;
  rootProject: string;
  requestedTasks: string[];
  modulePlugins: Record<string, string[]>;
  moduleEdges?: ModuleDependencyEdge[];
  nodes: GraphNode[];
  edges: GraphEdge[];
}

export interface TaskBridgeEdge {
  from: string;
  to: string;
  type: EdgeType;
  provenance: EdgeProvenance;
  configName?: string | null;
}

export interface ClassifiedPlugin {
  className: string;
  owner: PluginOwner;
  tier: PluginTier;
}

export interface TieredPlugins {
  primary: ClassifiedPlugin[];
  gradleBuiltin: ClassifiedPlugin[];
}

export interface ModuleSummary {
  module: string;
  taskCount: number;
  fanInModules: number;
  fanOutModules: number;
  taskFanIn: number;
  taskFanOut: number;
  plugins: string[];
  tieredPlugins?: TieredPlugins;
  entryRoots?: string[];
  exportedSurface?: number;
}

export interface ModuleCouplingSummary {
  fromModule: string;
  toModule: string;
  configs: string[];
  taskEdgeCount: number;
  observedEdgeCount: number;
  declaredEdgeCount: number;
  inferredEdgeCount: number;
  primaryConfigs: string[];
  secondaryConfigs: string[];
  isDirect: boolean;
  couplingKind?: CouplingKind;
  transitiveVia: string[];
  taskBridges?: TaskBridgeEdge[];
}

export interface ModulesReport {
  rootProject: string;
  totalModules: number;
  totalTasks: number;
  modules: ModuleSummary[];
  couplings: ModuleCouplingSummary[];
  activeVariant?: string | null;
  scopesIncluded?: DependencyScope[];
  hiddenNonMainModulePairs?: number;
  hiddenScopeCounts?: Record<string, number>;
  moduleCycles?: string[][];
}

export interface HotspotHub {
  taskPath: string;
  module: string;
  taskType: string;
  fanIn: number;
  crossModuleFanIn: number;
  fanOut: number;
  taskRole?: TaskRole;
}

export interface TransformBridgeProducer {
  taskPath: string;
  module: string;
  taskType: string;
  transformBridgeFanIn: number;
  consumerModules: string[];
}

export interface DependencyChain {
  hopCount: number;
  tasks: string[];
}

export interface HotspotsReport {
  rootProject: string;
  topLimit: number;
  couplingHubs: HotspotHub[];
  hiddenLifecycleAnchorHubs?: number;
  lifecycleAnchorHubs?: HotspotHub[];
  transformBridgeProducers: TransformBridgeProducer[];
  longestChain: DependencyChain;
}

export interface UiTaskEdgeBridge {
  from: string;
  to: string;
  fromModule: string;
  toModule: string;
  type: EdgeType;
  provenance: EdgeProvenance;
  configName?: string | null;
  isCrossModule: boolean;
  isDirectModuleDep: boolean;
  couplingKind?: CouplingKind;
  transitiveVia: string[];
  primaryConfigs: string[];
  secondaryConfigs: string[];
}

export interface UiSnapshotPayload {
  snapshotHash: string;
  snapshot: TaskGraphSnapshot;
  modules: ModulesReport;
  hotspots: HotspotsReport;
  longestDependencyChain?: DependencyChain;
  taskEdgeBridges: UiTaskEdgeBridge[];
  traces?: BuildTraceRef[];
  capabilities: Record<RunCapability, CapabilityStatus>;
}

export interface CachedSnapshotMeta {
  id: string;
  fileName: string;
  rootProject: string;
  requestedTasks: string[];
  generatedAt?: string | null;
  gradleVersion?: string | null;
  extractorVersion?: string | null;
  hooksFired?: boolean | null;
  gitBranch?: string | null;
  gitShortSha?: string | null;
  nodeCount: number;
  edgeCount: number;
  isActive: boolean;
  traces?: BuildTraceRef[];
  capabilities: Record<RunCapability, CapabilityStatus>;
}

export interface BuildRun {
  runId: string;
  meta: CachedSnapshotMeta;
  snapshot: UiSnapshotPayload | null;
  traces: BuildTraceRef[];
  capabilities: Record<RunCapability, CapabilityStatus>;
}

export interface UiSnapshotsPayload {
  activeSnapshotHash: string;
  snapshots: CachedSnapshotMeta[];
}

export interface UiStatusPayload {
  stale: boolean;
  currentHash: string;
  snapshotHash: string;
  refreshing: boolean;
}
