import { lazy, Suspense } from "react";
import { useTranslation } from "react-i18next";
import { Keyboard, MousePointerClick } from "lucide-react";
import { EdgeInspector } from "./EdgeInspector";
import { ModuleInspector } from "./ModuleInspector";
import { TaskInspector } from "./TaskInspector";
import { useTabsStore, type DocumentTabInstance } from "@/store/tabsStore";
import { DOCUMENT_TAB_KINDS, type EntityRef, type UiSnapshotPayload } from "@/types";

const QueryDetailsInspector = lazy(() =>
  import("./query/QueryDetailsInspector").then((m) => ({ default: m.QueryDetailsInspector }))
);
const StructuredDiffInspector = lazy(() =>
  import("./query/StructuredDiffInspector").then((m) => ({ default: m.StructuredDiffInspector }))
);

export function InspectorShell({
  runId,
  payload,
  activeTab,
  selectedRef,
  isArchitecture = true
}: {
  runId: string;
  payload: UiSnapshotPayload;
  activeTab: DocumentTabInstance;
  selectedRef: EntityRef | null;
  isArchitecture?: boolean;
}) {
  const { t } = useTranslation();
  const isDiff = isArchitecture && activeTab.kind === DOCUMENT_TAB_KINDS.DIFF;
  const isFocusQueryTab =
    isArchitecture &&
    (activeTab.kind === DOCUMENT_TAB_KINDS.WHY_PATH ||
      activeTab.kind === DOCUMENT_TAB_KINDS.BLAST_RADIUS);

  return (
    <aside className="gwire-panel border-l border-(--border)">
      <div className="gwire-panel-header">
        <span className="gwire-panel-title">
          {isDiff
            ? t("diff.inspectorTitle")
            : isFocusQueryTab && !selectedRef
              ? activeTab.kind === DOCUMENT_TAB_KINDS.WHY_PATH
                ? t("tabs.whyPath")
                : t("tabs.blastRadius")
              : t("tabs.inspector")}
        </span>
        {isFocusQueryTab && selectedRef && (
          <button
            type="button"
            onClick={() => useTabsStore.getState().setTabSelection(runId, activeTab.id, null, false)}
            className="cursor-pointer text-xs font-medium text-blue-600 hover:underline dark:text-blue-400"
          >
            {t("inspector.backToQuerySummary")}
          </button>
        )}
      </div>

      <div className="flex-1 overflow-y-auto">
        {isDiff ? (
          <Suspense fallback={<div className="p-4 text-xs text-(--text-muted)">{t("diff.loading")}</div>}>
            <StructuredDiffInspector runId={runId} payload={payload} tab={activeTab} />
          </Suspense>
        ) : !selectedRef ? (
          isFocusQueryTab ? (
            <Suspense fallback={<div className="p-4 text-xs text-(--text-muted)">{t("query.loading")}</div>}>
              <QueryDetailsInspector runId={runId} tab={activeTab} />
            </Suspense>
          ) : (
            <InspectorEmptyOnboarding />
          )
        ) : (
          <InspectorBody runId={runId} payload={payload} selectedRef={selectedRef} />
        )}
      </div>
    </aside>
  );
}

function InspectorBody({
  runId,
  payload,
  selectedRef
}: {
  runId: string;
  payload: UiSnapshotPayload;
  selectedRef: EntityRef;
}) {
  switch (selectedRef.kind) {
    case "module":
    case "stub":
      return (
        <ModuleInspector
          runId={runId}
          payload={payload}
          modulePath={selectedRef.module}
          stubFocusModule={selectedRef.kind === "stub" ? selectedRef.focusModule : undefined}
        />
      );
    case "task":
      return <TaskInspector runId={runId} payload={payload} taskPath={selectedRef.taskPath} />;
    case "module-edge":
      return (
        <EdgeInspector
          runId={runId}
          payload={payload}
          fromModule={selectedRef.fromModule}
          toModule={selectedRef.toModule}
        />
      );
    case "task-edge":
      return (
        <EdgeInspector
          runId={runId}
          payload={payload}
          taskFrom={selectedRef.from}
          taskTo={selectedRef.to}
          taskEdgeType={selectedRef.edgeType}
        />
      );
    case "diff-module":
    case "diff-task":
      return <InspectorEmptyOnboarding />;
  }
}

export function InspectorEmptyOnboarding() {
  const { t } = useTranslation();
  return (
    <div className="flex h-full flex-col items-center justify-center gap-4 p-6 text-center text-xs">
      <MousePointerClick className="h-7 w-7 text-(--text-muted)" />
      <div className="space-y-1">
        <div className="text-sm font-semibold text-(--text-primary)">{t("inspector.emptyTitle")}</div>
        <p className="text-(--text-muted)">{t("inspector.emptyHint")}</p>
      </div>
      <div className="w-full max-w-xs space-y-2 rounded-lg border border-(--border) bg-(--bg-elevated)/60 p-3 text-left text-(--text-secondary)">
        <div className="flex items-center gap-2 font-medium text-(--text-primary)">
          <Keyboard className="h-3.5 w-3.5 text-(--text-muted)" />
          <span>{t("inspector.onboardingTitle")}</span>
        </div>
        <ul className="space-y-1 text-xs text-(--text-muted)">
          <li>• {t("inspector.onboardingCtrlK")}</li>
          <li>• {t("inspector.onboardingDoubleClick")}</li>
          <li>• {t("inspector.onboardingClickNode")}</li>
          <li>• {t("inspector.onboardingRightClick")}</li>
        </ul>
      </div>
    </div>
  );
}
