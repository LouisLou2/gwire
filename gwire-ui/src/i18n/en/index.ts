import { commonEn } from "./common";
import { diagnosticsEn } from "./diagnostics";
import { inspectorEn } from "./inspector";
import { traceEn } from "./trace";
import { workspaceEn } from "./workspace";

export const en = {
  ...commonEn,
  ...workspaceEn,
  ...diagnosticsEn,
  ...inspectorEn,
  ...traceEn
} as const;
