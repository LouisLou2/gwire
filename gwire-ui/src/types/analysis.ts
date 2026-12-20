import type {
  BlastGranularity,
  BlastTargetKind,
  EdgeProvenance,
  EdgeType,
  EndpointKind,
  LayerObservationKind,
  PluginOwner,
  PluginTier,
  SourceLocationStatus,
  WiringOrigin
} from "./enums";
import type {
  GraphEdge,
  GraphNode,
  ModuleDependencyEdge,
  TieredPlugins
} from "./snapshot";

export interface PathStep {
  edge: GraphEdge;
  moduleConfigs: string[];
  primaryConfigs?: string[];
  secondaryConfigs?: string[];
  couplingRelationNote?: string | null;
}

export interface ModuleConfigAvoidance {
  module: string;
  registeredTasks: number;
  realizedBeforeGraph: number;
  realizedAtWhenReady: number;
  neededInGraph: number;
  extraDuringGraphCalc: number;
}

export interface ConfigurationAvoidanceSummary {
  totalModules: number;
  registeredTasks: number;
  realizedBeforeGraph: number;
  realizedAtWhenReady: number;
  neededInGraph: number;
  extraDuringGraphCalc: number;
  modules: ModuleConfigAvoidance[];
}

export interface PluginFootprintEntry {
  pluginClass: string;
  displayName: string;
  owner: PluginOwner;
  isCompilerPlugin: boolean;
  moduleCount: number;
  taskCount: number;
  modules: string[];
}

export interface ExplicitDependsEntry {
  step: PathStep;
  origin: WiringOrigin;
  fromTaskType: string;
  toTaskType: string;
}

export interface ExplicitDependsSummary {
  totalCount: number;
  projectAuthoredCount: number;
  thirdPartyCount: number;
  toolWiredCount: number;
  entries: ExplicitDependsEntry[];
}

export interface ModuleHop {
  fromModule: string;
  toModule: string;
  edgeType: EdgeType;
  provenance: EdgeProvenance;
  primaryConfigs: string[];
  secondaryConfigs: string[];
}

export interface ProjectedModulePath {
  modules: string[];
  hops: ModuleHop[];
}

export interface PathQueryResult {
  from?: string | null;
  to: string;
  fromKind: EndpointKind;
  toKind: EndpointKind;
  fromExists: boolean;
  toExists: boolean;
  paths: PathStep[][];
  modulePaths?: ProjectedModulePath[];
  fromSuggestions: string[];
  toSuggestions: string[];
}

export interface ModuleBlastNode {
  module: string;
  isSeed: boolean;
  impactedTaskCount: number;
  observedTaskCount: number;
  inferredTaskCount: number;
  totalModuleTasks: number;
}

export interface ModuleBlastEdge {
  fromModule: string;
  toModule: string;
  taskEdgeCount: number;
  observedEdgeCount: number;
  inferredEdgeCount: number;
  primaryConfigs: string[];
  secondaryConfigs: string[];
}

export interface ModuleBlastGraph {
  nodes: ModuleBlastNode[];
  edges: ModuleBlastEdge[];
}

export interface BlastRadiusResult {
  target: string;
  targetKind: BlastTargetKind;
  granularity?: BlastGranularity;
  targetExists: boolean;
  seedModules?: string[];
  seedTasks: string[];
  impactedModules: string[];
  observedImpactedTasks: string[];
  inferredImpactedTasks: string[];
  affectedRootTasks: string[];
  impactEdges: GraphEdge[];
  moduleGraph?: ModuleBlastGraph;
  suggestions: string[];
}

export interface PluginAttribution {
  owner: PluginOwner;
  tier?: PluginTier;
  matchedPlugin?: string | null;
  reason: string;
}

export interface NodeExplanation {
  targetTask: string;
  node?: GraphNode | null;
  isRequestedRoot: boolean;
  pluginAttribution?: PluginAttribution | null;
  modulePlugins: string[];
  tieredPlugins?: TieredPlugins;
  incomingEdges: PathStep[];
  outgoingEdges: PathStep[];
  moduleEdgesOut: ModuleDependencyEdge[];
  moduleEdgesIn: ModuleDependencyEdge[];
  suggestions: string[];
}

export interface SourceMatch {
  filePath: string;
  absoluteFilePath?: string | null;
  lineNumber: number;
  snippet: string;
  conventionPluginName?: string | null;
}

export interface SourceLocationResult {
  fromModule: string;
  toModule: string;
  status: SourceLocationStatus;
  buildFilePath?: string | null;
  absoluteFilePath?: string | null;
  lineNumber?: number | null;
  snippet?: string | null;
  matches?: SourceMatch[];
  conventionPlugins: string[];
}

export interface HealthReport {
  rootProject: string;
  totalModules: number;
  totalEvaluatedProjects?: number;
  totalTasks: number;
  activeVariant?: string | null;
  hiddenNonMainModulePairs?: number;
  hiddenScopeCounts?: Record<string, number>;
  moduleCycles?: string[][];
  apiExposures: Array<{
    fromModule: string;
    toModule: string;
    apiConfigs: string[];
    downstreamTransitiveConsumers: string[];
    transitiveTaskEdgeCount: number;
  }>;
  blastRadiusFootprint: Array<{
    module: string;
    impactedModuleCount: number;
    impactedTaskCount: number;
    observedTaskCount: number;
    inferredTaskCount: number;
    impactedModulePercent: number;
    impactedTaskPercent: number;
  }>;
  pluginFootprint?: PluginFootprintEntry[];
  explicitDependsSummary?: ExplicitDependsSummary;
  layerObservations: Array<{
    kind: LayerObservationKind;
    fromModule: string;
    toModule: string;
    primaryConfigs: string[];
    taskEdgeCount: number;
  }>;
  configurationAvoidance?: ConfigurationAvoidanceSummary | null;
}
