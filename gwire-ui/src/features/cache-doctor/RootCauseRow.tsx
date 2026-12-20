import { useMemo, useState } from "react";
import { useTranslation } from "react-i18next";
import { Box, ChevronDown, ChevronRight, Clock, ExternalLink, Search } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { VirtualList } from "@/components/ui/virtual-list";
import { buildIdeHref, formatDurationMs } from "@/lib/utils";
import type { RootCauseSummary } from "@/types";

function extractChangedFilePath(reasons: string[]): string | null {
  for (const r of reasons) {
    const match = r.match(/file\s+(\/[^\s]+)\s+has\s+(?:been\s+)?(?:changed|added|removed)/i);
    if (match?.[1]) return match[1];
  }
  return null;
}

export function RootCauseRow({
  root,
  ideScheme,
  onLocateInTimeline,
  onInspectTask
}: {
  root: RootCauseSummary;
  ideScheme: "idea" | "vscode";
  onLocateInTimeline: (taskPath: string) => void;
  onInspectTask: (taskPath: string, modulePath: string) => void;
}) {
  const { t } = useTranslation();
  const [cascadeExpanded, setCascadeExpanded] = useState(false);
  const [childQuery, setChildQuery] = useState("");

  const changedFile = extractChangedFilePath(root.executionReasons);
  const ideHref = buildIdeHref(ideScheme, changedFile, 1);

  const filteredChildren = useMemo(() => {
    const q = childQuery.trim().toLowerCase();
    if (!q) return root.sampleDownstreamTasks;
    return root.sampleDownstreamTasks.filter((p) => p.toLowerCase().includes(q));
  }, [root.sampleDownstreamTasks, childQuery]);

  return (
    <div className="space-y-2 px-3 py-2.5 text-xs">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex min-w-0 items-center gap-2">
          <Badge variant="declared">{root.outcome}</Badge>
          <span className="truncate font-mono-tabular font-semibold text-(--text-primary)">
            {root.taskPath}
          </span>
          {!root.isIncremental && <Badge>{t("trace.nonIncremental")}</Badge>}
        </div>

        <div className="flex shrink-0 items-center gap-1.5">
          <Button variant="ghost" onClick={() => onLocateInTimeline(root.taskPath)}>
            <Clock className="h-3 w-3" />
            <span>{t("trace.locateInTimeline")}</span>
          </Button>
          <Button variant="ghost" onClick={() => onInspectTask(root.taskPath, root.modulePath)}>
            <Search className="h-3 w-3" />
            <span>{t("trace.inspectTask")}</span>
          </Button>
          {ideHref && (
            <a href={ideHref} className="gwire-chip">
              <ExternalLink className="h-3 w-3" />
              <span>{t("trace.openSource")}</span>
            </a>
          )}
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-3 font-mono-tabular text-xs text-(--text-secondary)">
        <span>
          {t("trace.cascadingWorkLabel")}: <strong>{formatDurationMs(root.cascadingWorkMs)}</strong>
        </span>
        <span>
          {t("trace.wallSpanLabel")}: <strong>{formatDurationMs(root.cascadingWallSpanMs)}</strong>
        </span>
        <span>
          {t("trace.selfDurationLabel")}: <strong>{formatDurationMs(root.selfDurationMs)}</strong>
        </span>
        <span>
          {t("trace.downstreamCountLabel")}:{" "}
          <strong>
            {root.downstreamTaskCount}
            {root.sharedDownstreamTaskCount > 0
              ? ` (${root.sharedDownstreamTaskCount} ${t("trace.sharedTag")})`
              : ""}
          </strong>
        </span>
      </div>

      <div className="flex flex-wrap items-center gap-1.5">
        <Badge>{root.primaryReasonKind}</Badge>
        <span className="truncate font-mono-tabular text-xs text-(--text-muted)">
          {root.primaryReasonKey}
        </span>
      </div>

      {root.sampleDownstreamTasks.length > 0 && (
        <div className="space-y-1.5 pt-0.5">
          {cascadeExpanded && (
            <VirtualList
              items={filteredChildren}
              getItemKey={(childPath) => childPath}
              estimateSize={36}
              heightClass={filteredChildren.length > 6 ? "h-56" : "h-auto max-h-56"}
              filterQuery={root.sampleDownstreamTasks.length > 8 ? childQuery : undefined}
              onFilterChange={root.sampleDownstreamTasks.length > 8 ? setChildQuery : undefined}
              filterPlaceholder={t("common.filterPlaceholder")}
              countLabel={
                root.sampleDownstreamTasks.length > 8
                  ? t("common.showingCount", {
                      shown: filteredChildren.length,
                      total: root.sampleDownstreamTasks.length
                    })
                  : undefined
              }
              emptyText={t("common.noMatches")}
              renderItem={(childPath) => (
                <div className="flex items-center justify-between gap-2 px-2.5 py-1.5 text-xs hover:bg-(--bg-elevated)">
                  <div className="flex min-w-0 items-center gap-1.5">
                    <Box className="gwire-muted-icon-sm" />
                    <span className="gwire-mono-title text-xs">{childPath}</span>
                  </div>
                  <div className="flex shrink-0 items-center gap-1">
                    <Button variant="ghost" onClick={() => onLocateInTimeline(childPath)}>
                      <Clock className="h-3 w-3" />
                    </Button>
                    <Button variant="ghost" onClick={() => onInspectTask(childPath, root.modulePath)}>
                      <Search className="h-3 w-3" />
                    </Button>
                  </div>
                </div>
              )}
            />
          )}

          <button
            type="button"
            onClick={() => setCascadeExpanded((v) => !v)}
            className="inline-flex cursor-pointer items-center gap-1 text-xs font-medium text-(--text-muted) hover:text-(--text-primary)"
          >
            {cascadeExpanded ? (
              <ChevronDown className="h-3.5 w-3.5" />
            ) : (
              <ChevronRight className="h-3.5 w-3.5" />
            )}
            <span>
              {cascadeExpanded
                ? t("common.hideDownstream")
                : t("common.showDownstream", { count: root.sampleDownstreamTasks.length })}
            </span>
          </button>
        </div>
      )}
    </div>
  );
}
