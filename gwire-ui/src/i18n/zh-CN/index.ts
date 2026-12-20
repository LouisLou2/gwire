import { commonZh } from "./common";
import { diagnosticsZh } from "./diagnostics";
import { inspectorZh } from "./inspector";
import { traceZh } from "./trace";
import { workspaceZh } from "./workspace";

export const zhCN = {
  ...commonZh,
  ...workspaceZh,
  ...diagnosticsZh,
  ...inspectorZh,
  ...traceZh
} as const;
