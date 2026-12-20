import { useState } from "react";
import { useTranslation } from "react-i18next";
import { GitBranch } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { ProvenanceBadge } from "@/components/data/DataPrimitives";
import { ConfigsSection, InspectorHeader, RelationListCard } from "./InspectorPrimitives";
import { SourceLocationCard } from "./SourceLocationCard";
import { useTabsStore } from "@/store/tabsStore";
import { EDGE_PROVENANCES, EDGE_TYPES, type EdgeType, type UiSnapshotPayload, type UiTaskEdgeBridge } from "@/types";

interface EdgeInspectorProps {
  runId: string;
  payload: UiSnapshotPayload;
  fromModule?: string;
  toModule?: string;
  taskFrom?: string;
  taskTo?: string;
  taskEdgeType?: EdgeType;
}

export function EdgeInspector({
  runId,
  payload,
  fromModule,
  toModule,
  taskFrom,
  taskTo,
  taskEdgeType
}: EdgeInspectorProps) {
  const { t } = useTranslation();
  const [showSecondary, setShowSecondary] = useState(false);
  const [bridgesExpanded, setBridgesExpanded] = useState(false);
  const locate = useTabsStore((s) => s.locate);
  const openWhyPathTab = useTabsStore((s) => s.openWhyPathTab);

  const coupling =
    fromModule && toModule
      ? payload.modules.couplings.find(
          (c) => c.fromModule === fromModule && c.toModule === toModule
        )
      : undefined;

  if (coupling) {
    const isTransitive = !coupling.isDirect;
    return (
      <div className="space-y-4 p-4 text-xs">
        <InspectorHeader
          badges={
            <>
              <Badge>{t("inspector.moduleEdge")}</Badge>
              <Badge variant={coupling.isDirect ? "direct" : "transitive"}>
                {coupling.isDirect ? t("inspector.directDep") : t("inspector.transitiveDep")}
              </Badge>
            </>
          }
          locateLabel={t("inspector.locateOnCanvas")}
          onLocate={() =>
            locate({
              runId,
              kind: "module-edge",
              fromModule: coupling.fromModule,
              toModule: coupling.toModule
            })
          }
        >
          <div className="flex flex-wrap items-center gap-1.5 font-mono-tabular text-sm font-semibold text-(--text-primary)">
            <button
              type="button"
              onClick={() => locate({ runId, kind: "module", module: coupling.fromModule })}
              className="cursor-pointer underline decoration-(--border-strong) underline-offset-2 hover:text-blue-600 dark:hover:text-blue-400"
            >
              {coupling.fromModule}
            </button>
            <span className="text-(--text-muted)">→</span>
            <button
              type="button"
              onClick={() => locate({ runId, kind: "module", module: coupling.toModule })}
              className="cursor-pointer underline decoration-(--border-strong) underline-offset-2 hover:text-blue-600 dark:hover:text-blue-400"
            >
              {coupling.toModule}
            </button>
          </div>

          {isTransitive && coupling.transitiveVia.length > 0 && (
            <div className="space-y-2 rounded border border-amber-500/25 bg-amber-500/10 px-2.5 py-2 text-xs text-amber-800 dark:text-amber-200">
              <div>
                {t("inspector.transitiveExplanation", {
                  from: coupling.fromModule,
                  to: coupling.toModule,
                  via: coupling.transitiveVia.join(" → ")
                })}
              </div>
              <Button
                variant="default"
                onClick={() =>
                  void openWhyPathTab(runId, coupling.fromModule, coupling.toModule, false, {
                    pinned: true
                  })
                }
              >
                <GitBranch className="h-3.5 w-3.5" />
                {t("inspector.tracePath")}
              </Button>
            </div>
          )}

          <div className="flex flex-wrap gap-1.5">
            <ProvenanceBadge provenance={EDGE_PROVENANCES.OBSERVED} count={coupling.observedEdgeCount} />
            <ProvenanceBadge provenance={EDGE_PROVENANCES.DECLARED} count={coupling.declaredEdgeCount} />
            <ProvenanceBadge provenance={EDGE_PROVENANCES.INFERRED} count={coupling.inferredEdgeCount} />
          </div>
        </InspectorHeader>

        {coupling.isDirect && (
          <SourceLocationCard fromModule={coupling.fromModule} toModule={coupling.toModule} />
        )}

        <ConfigsSection
          primary={coupling.primaryConfigs}
          secondary={coupling.secondaryConfigs}
          expanded={showSecondary}
          onToggle={() => setShowSecondary((v) => !v)}
        />

        {coupling.taskBridges && coupling.taskBridges.length > 0 && (
          <RelationListCard
            title={t("inspector.taskBridges", { count: coupling.taskBridges.length })}
            items={coupling.taskBridges}
            defaultCount={6}
            expanded={bridgesExpanded}
            onToggle={() => setBridgesExpanded((v) => !v)}
            renderItem={(item, idx) => (
              <button
                key={`${idx}-${item.from}-${item.to}`}
                type="button"
                onClick={() =>
                  locate({ runId, kind: "task", taskPath: item.to, module: coupling.toModule })
                }
                className="w-full cursor-pointer px-2.5 py-2 text-left hover:bg-(--bg-elevated)"
              >
                <div className="gwire-mono-title text-xs">
                  {item.from}
                </div>
                <div className="truncate font-mono-tabular text-xs text-(--text-muted)">
                  → {item.to}
                </div>
                <div className="mt-1 flex items-center gap-1">
                  <Badge variant={item.type === EDGE_TYPES.TRANSFORM_BRIDGE ? "bridge" : "default"}>
                    {item.type}
                  </Badge>
                  <ProvenanceBadge provenance={item.provenance} />
                </div>
              </button>
            )}
          />
        )}
      </div>
    );
  }

  const bridge =
    taskFrom && taskTo
      ? payload.taskEdgeBridges.find(
          (b) => b.from === taskFrom && b.to === taskTo && (!taskEdgeType || b.type === taskEdgeType)
        )
      : undefined;

  return bridge ? <TaskBridgeInspector runId={runId} bridge={bridge} /> : null;
}

function TaskBridgeInspector({
  runId,
  bridge
}: {
  runId: string;
  bridge: UiTaskEdgeBridge;
}) {
  const { t } = useTranslation();
  const [showSecondary, setShowSecondary] = useState(false);
  const inspect = useTabsStore((s) => s.inspect);
  const locate = useTabsStore((s) => s.locate);

  return (
    <div className="space-y-4 p-4 text-xs">
      <InspectorHeader
        badges={
          <div className="flex flex-wrap items-center gap-1.5">
            <Badge>{t("inspector.taskEdge")}</Badge>
            <Badge variant={bridge.type === EDGE_TYPES.TRANSFORM_BRIDGE ? "bridge" : "default"}>
              {bridge.type}
            </Badge>
            <ProvenanceBadge provenance={bridge.provenance} />
          </div>
        }
        locateLabel={t("inspector.locateOnCanvas")}
        onLocate={() =>
          locate({
            runId,
            kind: "task-edge",
            from: bridge.from,
            to: bridge.to,
            edgeType: bridge.type
          })
        }
      >
        <div className="space-y-1 font-mono-tabular text-xs">
          <button
            type="button"
            onClick={() =>
              inspect({ runId, kind: "task", taskPath: bridge.from, module: bridge.fromModule })
            }
            className="block w-full cursor-pointer break-all text-left font-medium text-(--text-primary) hover:underline"
          >
            {bridge.from}
          </button>
          <div className="text-(--text-muted)">↓</div>
          <button
            type="button"
            onClick={() =>
              inspect({ runId, kind: "task", taskPath: bridge.to, module: bridge.toModule })
            }
            className="block w-full cursor-pointer break-all text-left font-medium text-(--text-primary) hover:underline"
          >
            {bridge.to}
          </button>
        </div>

        {bridge.isCrossModule && (
          <div className="flex flex-wrap items-center gap-1.5 text-xs">
            <button
              type="button"
              onClick={() => locate({ runId, kind: "module", module: bridge.fromModule })}
              className="cursor-pointer font-mono-tabular text-(--text-secondary) underline"
            >
              {bridge.fromModule}
            </button>
            <span className="text-(--text-muted)">→</span>
            <button
              type="button"
              onClick={() => locate({ runId, kind: "module", module: bridge.toModule })}
              className="cursor-pointer font-mono-tabular text-(--text-secondary) underline"
            >
              {bridge.toModule}
            </button>
            <Badge variant={bridge.isDirectModuleDep ? "direct" : "transitive"}>
              {bridge.isDirectModuleDep ? t("inspector.directDep") : t("inspector.transitiveDep")}
            </Badge>
          </div>
        )}

        {!bridge.isDirectModuleDep && bridge.transitiveVia.length > 0 && (
          <div className="rounded border border-amber-500/25 bg-amber-500/10 px-2.5 py-2 text-xs text-amber-800 dark:text-amber-200">
            {t("inspector.transitiveExplanation", {
              from: bridge.fromModule,
              to: bridge.toModule,
              via: bridge.transitiveVia.join(" → ")
            })}
          </div>
        )}
      </InspectorHeader>

      {bridge.isCrossModule && bridge.isDirectModuleDep && (
        <SourceLocationCard fromModule={bridge.fromModule} toModule={bridge.toModule} />
      )}

      <ConfigsSection
        primary={bridge.primaryConfigs}
        secondary={bridge.secondaryConfigs}
        expanded={showSecondary}
        onToggle={() => setShowSecondary((v) => !v)}
      />
    </div>
  );
}
