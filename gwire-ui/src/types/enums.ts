export const EDGE_TYPES = {
  ARTIFACT_BRIDGE: "ARTIFACT_BRIDGE",
  TRANSFORM_BRIDGE: "TRANSFORM_BRIDGE",
  EXPLICIT_DEPENDS: "EXPLICIT_DEPENDS",
  ORDERING_ONLY: "ORDERING_ONLY",
  FINALIZER: "FINALIZER"
} as const;
export type EdgeType = (typeof EDGE_TYPES)[keyof typeof EDGE_TYPES];

export const EDGE_PROVENANCES = {
  OBSERVED: "OBSERVED",
  DECLARED: "DECLARED",
  INFERRED: "INFERRED"
} as const;
export type EdgeProvenance = (typeof EDGE_PROVENANCES)[keyof typeof EDGE_PROVENANCES];

export const PLUGIN_OWNERS = {
  AGP: "AGP",
  KGP: "KGP",
  COMPOSE: "Compose",
  HILT: "Hilt Plugin",
  KSP: "KSP Plugin",
  THIRD_PARTY: "Third-Party Plugin",
  CONVENTION: "Convention Plugin",
  GRADLE_CORE: "Gradle Core",
  CUSTOM: "Custom Task"
} as const;
export type PluginOwner = (typeof PLUGIN_OWNERS)[keyof typeof PLUGIN_OWNERS];

export const PLUGIN_TIERS = {
  PRIMARY: "primary",
  GRADLE_BUILTIN: "gradle_builtin"
} as const;
export type PluginTier = (typeof PLUGIN_TIERS)[keyof typeof PLUGIN_TIERS];

export const DEPENDENCY_SCOPES = {
  MAIN: "MAIN",
  TEST: "TEST",
  ANDROID_TEST: "ANDROID_TEST",
  LINT: "LINT",
  UNKNOWN: "UNKNOWN"
} as const;
export type DependencyScope = (typeof DEPENDENCY_SCOPES)[keyof typeof DEPENDENCY_SCOPES];

export const TASK_ROLES = {
  WORK: "WORK",
  LIFECYCLE_ANCHOR: "LIFECYCLE_ANCHOR",
  UNKNOWN: "UNKNOWN"
} as const;
export type TaskRole = (typeof TASK_ROLES)[keyof typeof TASK_ROLES];

export const COUPLING_KINDS = {
  DIRECT: "direct",
  TRANSITIVE: "transitive"
} as const;
export type CouplingKind = (typeof COUPLING_KINDS)[keyof typeof COUPLING_KINDS];

export const RUN_CAPABILITIES = {
  STATIC_GRAPH: "static_graph",
  CONFIG_AVOIDANCE: "config_avoidance",
  EXECUTION_TRACE: "execution_trace",
  CACHE_DIAGNOSTICS: "cache_diagnostics"
} as const;
export type RunCapability = (typeof RUN_CAPABILITIES)[keyof typeof RUN_CAPABILITIES];

export const UNAVAILABLE_REASONS = {
  NO_TRACE_RECORDED: "NO_TRACE_RECORDED",
  LEGACY_EXTRACTOR: "LEGACY_EXTRACTOR"
} as const;
export type UnavailableReasonCode =
  (typeof UNAVAILABLE_REASONS)[keyof typeof UNAVAILABLE_REASONS];

export const BLAST_GRANULARITIES = {
  TASK: "task",
  MODULE: "module"
} as const;
export type BlastGranularity = (typeof BLAST_GRANULARITIES)[keyof typeof BLAST_GRANULARITIES];

export const SOURCE_LOCATION_STATUSES = {
  FOUND_DIRECT: "FOUND_DIRECT",
  FOUND_IN_CONVENTION_PLUGIN: "FOUND_IN_CONVENTION_PLUGIN",
  DECLARED_VIA_CONVENTION_OR_EXTERNAL: "DECLARED_VIA_CONVENTION_OR_EXTERNAL",
  BUILD_FILE_NOT_FOUND: "BUILD_FILE_NOT_FOUND"
} as const;
export type SourceLocationStatus =
  (typeof SOURCE_LOCATION_STATUSES)[keyof typeof SOURCE_LOCATION_STATUSES];

export const WIRING_ORIGINS = {
  TOOL_WIRED: "TOOL_WIRED",
  THIRD_PARTY: "THIRD_PARTY",
  PROJECT_AUTHORED: "PROJECT_AUTHORED"
} as const;
export type WiringOrigin = (typeof WIRING_ORIGINS)[keyof typeof WIRING_ORIGINS];

export const LAYER_OBSERVATION_KINDS = {
  CORE_TO_FEATURE: "CORE_TO_FEATURE",
  FEATURE_IMPL_TO_FEATURE_IMPL: "FEATURE_IMPL_TO_FEATURE_IMPL"
} as const;
export type LayerObservationKind =
  (typeof LAYER_OBSERVATION_KINDS)[keyof typeof LAYER_OBSERVATION_KINDS];

export const ENDPOINT_KINDS = {
  TASK: "TASK",
  MODULE: "MODULE",
  ROOTS: "ROOTS",
  UNKNOWN: "UNKNOWN"
} as const;
export type EndpointKind = (typeof ENDPOINT_KINDS)[keyof typeof ENDPOINT_KINDS];

export const BLAST_TARGET_KINDS = {
  TASK: "TASK",
  MODULE: "MODULE",
  UNKNOWN: "UNKNOWN"
} as const;
export type BlastTargetKind = (typeof BLAST_TARGET_KINDS)[keyof typeof BLAST_TARGET_KINDS];
