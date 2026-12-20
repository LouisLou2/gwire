import {
  DOCUMENT_TAB_KINDS,
  type BlastGranularity,
  type EdgeType
} from "@/types";

const STUB_PREFIX = "stub::";
const NAMESPACE_PREFIX = "ns::";
const MODULE_EDGE_PREFIX = "mod-edge::";
const TASK_EDGE_PREFIX = "task-edge::";
const STUB_EDGE_PREFIX = "stub-edge::";
const NAMESPACE_EDGE_PREFIX = "ns-edge::";

/** Builds the synthetic Cytoscape ID for an external module stub node. */
export function stubNodeId(modulePath: string): string {
  return `${STUB_PREFIX}${modulePath}`;
}

/** Builds the synthetic Cytoscape ID for a namespace compound container. */
export function namespaceNodeId(ns: string): string {
  return `${NAMESPACE_PREFIX}${ns}`;
}

export function moduleEdgeId(fromModule: string, toModule: string): string {
  return `${MODULE_EDGE_PREFIX}${fromModule}->${toModule}`;
}

export function taskEdgeId(from: string, to: string, edgeType: EdgeType): string {
  return `${TASK_EDGE_PREFIX}${from}->${to}::${edgeType}`;
}

export function stubEdgeId(groupKey: string): string {
  return `${STUB_EDGE_PREFIX}${groupKey}`;
}

const FOCUS_EDGE_PREFIX = "focus-edge::";
const BLAST_MODULE_EDGE_PREFIX = "blast-mod::";
const DIFF_MODULE_EDGE_PREFIX = "diff-mod::";
const DIFF_TASK_EDGE_PREFIX = "diff-task::";

export function namespaceEdgeId(fromNs: string, toNs: string): string {
  return `${NAMESPACE_EDGE_PREFIX}${fromNs}->${toNs}`;
}

export function focusEdgeId(from: string, to: string, edgeType: EdgeType): string {
  return `${FOCUS_EDGE_PREFIX}${from}->${to}::${edgeType}`;
}

export function blastModuleEdgeId(fromModule: string, toModule: string): string {
  return `${BLAST_MODULE_EDGE_PREFIX}${fromModule}->${toModule}`;
}

export function diffModuleEdgeId(fromModule: string, toModule: string, status: string): string {
  return `${DIFF_MODULE_EDGE_PREFIX}${status}::${fromModule}->${toModule}`;
}

export function diffTaskEdgeId(
  from: string,
  to: string,
  edgeType: EdgeType,
  status: string
): string {
  return `${DIFF_TASK_EDGE_PREFIX}${status}::${from}->${to}::${edgeType}`;
}

/** Extracts the owning Gradle module path from a full task path (e.g. `:core:model:compileKotlin` -> `:core:model`). */
export function moduleOfTaskPath(taskPath: string): string {
  return taskPath.slice(0, Math.max(1, taskPath.lastIndexOf(":"))) || ":";
}

/**
 * Returns all ancestor Gradle namespace prefixes ordered shallow-to-deep.
 * Example: `:feature:bookmarks:impl` -> `[":feature", ":feature:bookmarks"]`.
 */
export function moduleNamespaceChain(modulePath: string): string[] {
  if (!modulePath || modulePath === ":") return [];
  const segments = modulePath.replace(/^:/, "").split(":").filter(Boolean);
  if (segments.length < 2) return [];
  const chain: string[] = [];
  for (let i = 1; i < segments.length; i++) {
    chain.push(`:${segments.slice(0, i).join(":")}`);
  }
  return chain;
}

export function tabKeyModules(): string {
  return DOCUMENT_TAB_KINDS.MODULES;
}

export function tabKeyModuleTasks(modulePath: string): string {
  return `${DOCUMENT_TAB_KINDS.MODULE_TASKS}::${modulePath}`;
}

export function tabKeyWhyPath(from: string | null | undefined, to: string): string {
  return `${DOCUMENT_TAB_KINDS.WHY_PATH}::${from?.trim() || "roots"}->${to}`;
}

export function tabKeyBlastRadius(target: string, granularity: BlastGranularity): string {
  return `${DOCUMENT_TAB_KINDS.BLAST_RADIUS}::${granularity}::${target}`;
}

export function tabKeyDiff(baselineRunId: string, currentRunId: string): string {
  return `${DOCUMENT_TAB_KINDS.DIFF}::${baselineRunId}..${currentRunId}`;
}
