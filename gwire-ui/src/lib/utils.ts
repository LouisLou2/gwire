import { clsx, type ClassValue } from "clsx";
import { twMerge } from "tailwind-merge";
import type { IdeScheme } from "@/types";

export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs));
}

export function buildIdeHref(
  scheme: IdeScheme,
  filePath: string | null | undefined,
  lineNumber: number
): string | null {
  if (!filePath) return null;
  return scheme === "vscode"
    ? `vscode://file/${encodeURI(filePath)}:${lineNumber}`
    : `idea://open?file=${encodeURIComponent(filePath)}&line=${lineNumber}`;
}

export function formatDurationMs(ms: number): string {
  if (ms < 1000) return `${Math.round(ms)}ms`;
  const secs = ms / 1000;
  return secs >= 60 ? `${(secs / 60).toFixed(1)}m` : `${secs.toFixed(2)}s`;
}
