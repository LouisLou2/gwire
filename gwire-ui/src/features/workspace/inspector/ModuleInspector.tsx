import { useState } from "react";
import { useTranslation } from "react-i18next";
import { ArrowRight, FileCode2, Flame, GitBranch, Layers } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { CollapsibleList, Section, StatGrid } from "@/components/data/DataPrimitives";
import { ConfigChipList, InspectorHeader, RelationListCard } from "./InspectorPrimitives";
import { SourceLocationCard } from "./SourceLocationCard";
import { useTabsStore } from "@/store/tabsStore";
import type { ModuleCouplingSummary, UiSnapshotPayload } from "@/types";

interface ModuleInspectorProps {
  runId: string;
  payload: UiSnapshotPayload;
  modulePath: string;
  stubFocusModule?: string;
}

export function ModuleInspector({
  runId,
  payload,
  modulePath,
  stubFocusModule
}: ModuleInspectorProps) {
  const { t } = useTranslation();
  const inspect = useTabsStore((s) => s.inspect);
  const locate = useTabsStore((s) => s.locate);
  const openModuleTasksTab = useTabsStore((s) => s.openModuleTasksTab);
  const openWhyPathTab = useTabsStore((s) => s.openWhyPathTab);
  const openBlastRadiusTab = useTabsStore((s) => s.openBlastRadiusTab);
  const [showBuiltin, setShowBuiltin] = useState(false);

  if (stubFocusModule) {
    return (
      <StubInspector
        runId={runId}
        payload={payload}
        modulePath={modulePath}
        stubFocusModule={stubFocusModule}
      />
    );
  }

  const summary = payload.modules.modules.find((m) => m.module === modulePath);
  const outgoing = payload.modules.couplings.filter((c) => c.fromModule === modulePath);
  const incoming = payload.modules.couplings.filter((c) => c.toModule === modulePath);
  const primaryPlugins = summary?.tieredPlugins?.primary ?? [];
  const builtinPlugins = summary?.tieredPlugins?.gradleBuiltin ?? [];

  const stats = summary
    ? [
        { label: t("overview.tasksCount"), value: summary.taskCount },
        { label: "Fan-In", value: summary.fanInModules },
        { label: "Fan-Out", value: summary.fanOutModules },
        ...((summary.entryRoots?.length ?? 0) > 0
          ? [{ label: t("inspector.entryRoots"), value: summary.entryRoots?.length }]
          : []),
        ...((summary.exportedSurface ?? 0) > 0
          ? [{ label: t("inspector.exportedSurface"), value: summary.exportedSurface }]
          : [])
      ]
    : [];

  return (
    <div className="space-y-4 p-4 text-xs">
      <InspectorHeader
        badges={<Badge>{t("inspector.moduleCard")}</Badge>}
        title={modulePath}
        locateLabel={t("inspector.locateOnCanvas")}
        onLocate={() => locate({ runId, kind: "module", module: modulePath })}
      >
        <StatGrid items={stats} />
        <div className="flex flex-wrap gap-1.5">
          <Button variant="primary" onClick={() => openModuleTasksTab(runId, modulePath, { pinned: true })}>
            <Layers className="h-3.5 w-3.5" />
            {t("inspector.drillIntoModule")}
          </Button>
          <Button variant="default" onClick={() => void openWhyPathTab(runId, null, modulePath, false, { pinned: true })}>
            <GitBranch className="h-3.5 w-3.5" />
            {t("inspector.traceFromRoot")}
          </Button>
          <Button variant="default" onClick={() => void openBlastRadiusTab(runId, modulePath, "module", { pinned: true })}>
            <Flame className="h-3.5 w-3.5" />
            {t("inspector.blastRadius")}
          </Button>
        </div>
      </InspectorHeader>

      <ConfigChipList
        title={t("inspector.appliedPlugins")}
        primary={primaryPlugins.map((p) => ({
          key: p.className,
          label: p.className.split(".").pop() ?? p.className,
          title: p.className
        }))}
        secondary={builtinPlugins.map((p) => ({
          key: p.className,
          label: p.className.split(".").pop() ?? p.className,
          title: p.className
        }))}
        expanded={showBuiltin}
        onToggle={() => setShowBuiltin((v) => !v)}
        expandLabel={t("inspector.showBuiltinPlugins", { count: builtinPlugins.length })}
      />

      <Section title={t("inspector.moduleDepsOut", { count: outgoing.length })}>
        <CouplingList
          items={outgoing}
          direction="out"
          onSelect={(c) =>
            inspect({
              runId,
              kind: "module-edge",
              fromModule: c.fromModule,
              toModule: c.toModule
            })
          }
        />
      </Section>

      <Section title={t("inspector.moduleDepsIn", { count: incoming.length })}>
        <CouplingList
          items={incoming}
          direction="in"
          onSelect={(c) =>
            inspect({
              runId,
              kind: "module-edge",
              fromModule: c.fromModule,
              toModule: c.toModule
            })
          }
        />
      </Section>
    </div>
  );
}

function StubInspector({
  runId,
  payload,
  modulePath,
  stubFocusModule
}: {
  runId: string;
  payload: UiSnapshotPayload;
  modulePath: string;
  stubFocusModule: string;
}) {
  const { t } = useTranslation();
  const inspect = useTabsStore((s) => s.inspect);
  const locate = useTabsStore((s) => s.locate);
  const openModuleTasksTab = useTabsStore((s) => s.openModuleTasksTab);
  const openWhyPathTab = useTabsStore((s) => s.openWhyPathTab);
  const openBlastRadiusTab = useTabsStore((s) => s.openBlastRadiusTab);
  const [expanded, setExpanded] = useState(false);

  const touching = payload.taskEdgeBridges.filter(
    (b) =>
      (b.fromModule === modulePath && b.toModule === stubFocusModule) ||
      (b.toModule === modulePath && b.fromModule === stubFocusModule)
  );

  return (
    <div className="space-y-4 p-4 text-xs">
      <InspectorHeader
        badges={<Badge>{t("inspector.externalStub")}</Badge>}
        title={modulePath}
        locateLabel={t("inspector.locateOnCanvas")}
        onLocate={() => locate({ runId, kind: "stub", module: modulePath, focusModule: stubFocusModule })}
        subtitle={
          <p className="text-(--text-muted)">
            {t("inspector.stubDescription", { module: modulePath, focus: stubFocusModule })}
          </p>
        }
      >
        <div className="flex flex-wrap gap-1.5 pt-1">
          <Button variant="primary" onClick={() => openModuleTasksTab(runId, modulePath, { pinned: true })}>
            <Layers className="h-3.5 w-3.5" />
            {t("inspector.openExternalModule", { module: modulePath })}
          </Button>
          <Button variant="default" onClick={() => void openWhyPathTab(runId, null, modulePath, false, { pinned: true })}>
            <GitBranch className="h-3.5 w-3.5" />
            {t("inspector.traceFromRoot")}
          </Button>
          <Button variant="default" onClick={() => void openBlastRadiusTab(runId, modulePath, "module", { pinned: true })}>
            <Flame className="h-3.5 w-3.5" />
            {t("inspector.blastRadius")}
          </Button>
        </div>
      </InspectorHeader>

      <RelationListCard
        title={t("inspector.taskBridges", { count: touching.length })}
        items={touching}
        defaultCount={8}
        expanded={expanded}
        onToggle={() => setExpanded((v) => !v)}
        renderItem={(b, i) => (
          <button
            key={`${i}-${b.from}-${b.to}`}
            type="button"
            onClick={() => inspect({ runId, kind: "task-edge", from: b.from, to: b.to, edgeType: b.type })}
            className="w-full cursor-pointer px-2.5 py-2 text-left hover:bg-(--bg-elevated)"
          >
            <div className="gwire-mono-title text-xs">{b.from}</div>
            <div className="truncate font-mono-tabular text-xs text-(--text-muted)">→ {b.to}</div>
          </button>
        )}
      />
    </div>
  );
}

function CouplingList({
  items,
  direction,
  onSelect
}: {
  items: ModuleCouplingSummary[];
  direction: "in" | "out";
  onSelect: (c: ModuleCouplingSummary) => void;
}) {
  const { t } = useTranslation();
  const [expanded, setExpanded] = useState(false);
  const [sourceKey, setSourceKey] = useState<string | null>(null);

  return (
    <CollapsibleList
      items={items}
      defaultCount={6}
      expanded={expanded}
      onToggle={() => setExpanded((v) => !v)}
      emptyText={t("inspector.noItems")}
      renderItem={(c) => {
        const edgeKey = `${c.fromModule}->${c.toModule}`;
        const canShowSource = direction === "out" && c.isDirect;
        const sourceOpen = canShowSource && sourceKey === edgeKey;
        return (
          <div key={edgeKey}>
            <div className="flex items-center justify-between gap-2 px-2.5 py-2 hover:bg-(--bg-elevated)">
              <button
                type="button"
                onClick={() => onSelect(c)}
                className="min-w-0 flex-1 cursor-pointer truncate text-left font-mono-tabular text-xs text-(--text-primary) hover:underline"
              >
                {direction === "out" ? c.toModule : c.fromModule}
              </button>
              <div className="flex shrink-0 items-center gap-1.5">
                {canShowSource && (
                  <Button
                    variant={sourceOpen ? "primary" : "ghost"}
                    size="icon"
                    title={t("source.toggleInline")}
                    onClick={() => setSourceKey(sourceOpen ? null : edgeKey)}
                  >
                    <FileCode2 className="h-3 w-3" />
                  </Button>
                )}
                <Badge variant={c.isDirect ? "direct" : "transitive"}>{c.taskEdgeCount}</Badge>
                <ArrowRight className="h-3 w-3 text-(--text-muted)" />
              </div>
            </div>
            {sourceOpen && (
              <div className="border-t border-(--border) bg-(--bg-canvas) p-2.5">
                <SourceLocationCard fromModule={c.fromModule} toModule={c.toModule} />
              </div>
            )}
          </div>
        );
      }}
    />
  );
}
