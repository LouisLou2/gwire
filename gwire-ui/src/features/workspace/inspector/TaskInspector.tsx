import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Anchor, Box, Flame, GitBranch } from "lucide-react";
import { fetchExplain } from "@/api/client";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Section } from "@/components/data/DataPrimitives";
import { ConfigChipList, InspectorHeader, RelationListCard } from "./InspectorPrimitives";
import { TaskLiveSpanSection } from "./TaskLiveSpanSection";
import { useTabsStore } from "@/store/tabsStore";
import { stripModulePrefix } from "@/features/graph/builders/graphHelpers";
import { TASK_ROLES, type NodeExplanation, type UiSnapshotPayload } from "@/types";

export function TaskInspector({
  runId,
  payload,
  taskPath
}: {
  runId: string;
  payload: UiSnapshotPayload;
  taskPath: string;
}) {
  const { t } = useTranslation();
  const [explanation, setExplanation] = useState<NodeExplanation | null>(null);
  const [showModulePlugins, setShowModulePlugins] = useState(false);
  const [outExpanded, setOutExpanded] = useState(false);
  const [inExpanded, setInExpanded] = useState(false);

  const inspect = useTabsStore((s) => s.inspect);
  const locate = useTabsStore((s) => s.locate);
  const openModuleTasksTab = useTabsStore((s) => s.openModuleTasksTab);
  const openWhyPathTab = useTabsStore((s) => s.openWhyPathTab);
  const openBlastRadiusTab = useTabsStore((s) => s.openBlastRadiusTab);

  useEffect(() => {
    const controller = new AbortController();
    fetchExplain(taskPath, controller.signal)
      .then((res) => {
        if (!controller.signal.aborted) setExplanation(res);
      })
      .catch(() => {
        if (!controller.signal.aborted) setExplanation(null);
      });
    return () => controller.abort();
  }, [runId, taskPath]);

  const fallbackNode = payload.snapshot.nodes.find((n) => n.path === taskPath);
  const node = explanation?.node ?? fallbackNode;
  const ownerModule = node?.module ?? ":";
  const shortName = node ? stripModulePrefix(taskPath, node.module) : taskPath;
  const primaryPlugins = explanation?.tieredPlugins?.primary ?? [];
  const builtinPlugins = explanation?.tieredPlugins?.gradleBuiltin ?? [];
  const isAnchor = node?.taskRole === TASK_ROLES.LIFECYCLE_ANCHOR;
  const inspectTask = (path: string) =>
    inspect({
      runId,
      kind: "task",
      taskPath: path,
      module: payload.snapshot.nodes.find((n) => n.path === path)?.module ?? ownerModule
    });

  return (
    <div className="space-y-4 p-4 text-xs">
      <InspectorHeader
        badges={
          <>
            <Badge>{t("inspector.taskNode")}</Badge>
            {isAnchor && (
              <Badge variant="declared" className="gap-1">
                <Anchor className="h-3 w-3" />
                {t("inspector.lifecycleAnchor")}
              </Badge>
            )}
            {explanation?.isRequestedRoot && (
              <Badge variant="observed">{t("inspector.requestedRoot")}</Badge>
            )}
          </>
        }
        title={shortName}
        subtitle={<div className="break-all font-mono-tabular text-xs text-(--text-muted)">{taskPath}</div>}
        locateLabel={t("inspector.locateOnCanvas")}
        onLocate={() => locate({ runId, kind: "task", taskPath, module: ownerModule })}
      >
        <div className="flex flex-wrap gap-1.5">
          <Button variant="default" onClick={() => void openWhyPathTab(runId, null, taskPath, false, { pinned: true })}>
            <GitBranch className="h-3.5 w-3.5" />
            {t("inspector.traceFromRoot")}
          </Button>
          <Button variant="default" onClick={() => void openBlastRadiusTab(runId, taskPath, "task", { pinned: true })}>
            <Flame className="h-3.5 w-3.5" />
            {t("inspector.blastRadius")}
          </Button>
        </div>

        {node && (
          <div className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 pt-1 text-xs">
            <span className="text-(--text-muted)">{t("inspector.moduleLabel")}</span>
            <button
              type="button"
              onClick={() => openModuleTasksTab(runId, node.module, { pinned: true })}
              className="w-fit cursor-pointer font-mono-tabular text-(--text-primary) underline"
            >
              {node.module}
            </button>
            <span className="text-(--text-muted)">{t("inspector.taskType")}</span>
            <span className="gwire-mono-title" title={node.taskType}>
              {node.taskType}
            </span>
            <span className="text-(--text-muted)">{t("inspector.degrees")}</span>
            <span className="font-mono-tabular text-(--text-primary)">
              {node.inDegree} / {node.outDegree}
            </span>
          </div>
        )}
      </InspectorHeader>

      {explanation?.pluginAttribution && (
        <Section title={t("inspector.pluginAttribution")}>
          <div className="font-mono-tabular text-xs font-medium text-(--text-primary)">
            {explanation.pluginAttribution.owner}
            {explanation.pluginAttribution.matchedPlugin
              ? ` · ${explanation.pluginAttribution.matchedPlugin.split(".").pop()}`
              : ""}
          </div>
          <div className="text-xs text-(--text-muted)">{explanation.pluginAttribution.reason}</div>
          {(primaryPlugins.length > 0 || builtinPlugins.length > 0) && (
            <ConfigChipList
              title=""
              primary={[]}
              secondary={[...primaryPlugins, ...builtinPlugins].map((p) => ({
                key: p.className,
                label: p.className.split(".").pop() ?? p.className,
                title: p.className
              }))}
              expanded={showModulePlugins}
              onToggle={() => setShowModulePlugins((v) => !v)}
              expandLabel={t("inspector.showModulePlugins", {
                count: primaryPlugins.length + builtinPlugins.length
              })}
            />
          )}
        </Section>
      )}

      <TaskLiveSpanSection runId={runId} taskPath={taskPath} />

      {explanation && (
        <>
          <RelationListCard
            title={t("inspector.outgoingDependencies", { count: explanation.outgoingEdges.length })}
            items={explanation.outgoingEdges}
            defaultCount={6}
            expanded={outExpanded}
            onToggle={() => setOutExpanded((v) => !v)}
            emptyText={t("inspector.noItems")}
            renderItem={(step, i) => (
              <button
                key={`${i}-${step.edge.to}-${step.edge.type}`}
                type="button"
                onClick={() => inspectTask(step.edge.to)}
                className="gwire-list-row"
              >
                <div className="flex min-w-0 items-center gap-1.5">
                  <Box className="gwire-muted-icon" />
                  <span className="gwire-mono-title text-xs">
                    {step.edge.to}
                  </span>
                </div>
                <Badge>{step.edge.type}</Badge>
              </button>
            )}
          />

          <RelationListCard
            title={t("inspector.incomingDependents", { count: explanation.incomingEdges.length })}
            items={explanation.incomingEdges}
            defaultCount={6}
            expanded={inExpanded}
            onToggle={() => setInExpanded((v) => !v)}
            emptyText={t("inspector.noItems")}
            renderItem={(step, i) => (
              <button
                key={`${i}-${step.edge.from}-${step.edge.type}`}
                type="button"
                onClick={() => inspectTask(step.edge.from)}
                className="gwire-list-row"
              >
                <div className="flex min-w-0 items-center gap-1.5">
                  <Box className="gwire-muted-icon" />
                  <span className="gwire-mono-title text-xs">
                    {step.edge.from}
                  </span>
                </div>
                <Badge>{step.edge.type}</Badge>
              </button>
            )}
          />
        </>
      )}
    </div>
  );
}
