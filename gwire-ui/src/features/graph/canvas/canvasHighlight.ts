import type cytoscape from "cytoscape";
import { stubNodeId } from "@/lib/entityIds";
import {
  DOCUMENT_TAB_KINDS,
  type DocumentTabKind,
  type EntityRef,
  type ExternalNodeMode,
  type HighlightOverlay
} from "@/types";
import { CY_CLASSES, CY_DATA_KEYS } from "../theme/cyClasses";
import { resolveSelectedElementId } from "./canvasEvents";

function resolveOverlayNodeId(
  rawTaskId: string,
  cy: cytoscape.Core,
  externalNodeMode: ExternalNodeMode,
  taskModules: Record<string, string>
): string {
  const direct = cy.getElementById(rawTaskId);
  if (direct.nonempty()) return rawTaskId;
  if (externalNodeMode === "stubs") {
    const mod = taskModules[rawTaskId];
    if (mod) return stubNodeId(mod);
  }
  return rawTaskId;
}

export function applyBidirectionalHighlight(
  cy: cytoscape.Core,
  selectedRef: EntityRef | null,
  canvasDimmed: boolean,
  externalNodeMode: ExternalNodeMode,
  tabKind?: DocumentTabKind,
  overlay?: HighlightOverlay | null
): void {
  const selectedId = resolveSelectedElementId(selectedRef, externalNodeMode, cy);

  cy.batch(() => {
    cy.elements().removeClass(
      `${CY_CLASSES.SELECTED} ${CY_CLASSES.OUTGOING_HL} ${CY_CLASSES.INCOMING_HL} ${CY_CLASSES.DIMMED} ${CY_CLASSES.WHY_HL} ${CY_CLASSES.BLAST_HL} ${CY_CLASSES.ENDPOINT_FROM} ${CY_CLASSES.ENDPOINT_TO} ${CY_CLASSES.ENDPOINT_ORIGIN}`
    );

    const overlayActive = cy.collection();
    if (overlay && tabKind !== DOCUMENT_TAB_KINDS.DIFF) {
      const cls = overlay.mode === "blast" ? CY_CLASSES.BLAST_HL : CY_CLASSES.WHY_HL;
      const isModulesTab = tabKind === DOCUMENT_TAB_KINDS.MODULES;
      const rawNodeIds = isModulesTab ? overlay.moduleIds : overlay.nodeIds;

      for (const id of rawNodeIds) {
        const resolvedId = isModulesTab
          ? id
          : resolveOverlayNodeId(id, cy, externalNodeMode, overlay.taskModules);
        const el = cy.getElementById(resolvedId);
        if (el.nonempty()) {
          el.addClass(cls);
          overlayActive.merge(el);
        }
      }

      const edgePairKeys = new Set<string>();
      if (isModulesTab) {
        for (const e of overlay.moduleEdges) edgePairKeys.add(`${e.fromModule}->${e.toModule}`);
      } else {
        for (const e of overlay.edges) {
          const fromId = resolveOverlayNodeId(e.from, cy, externalNodeMode, overlay.taskModules);
          const toId = resolveOverlayNodeId(e.to, cy, externalNodeMode, overlay.taskModules);
          if (fromId !== toId) edgePairKeys.add(`${fromId}->${toId}`);
        }
      }

      cy.edges().forEach((edge) => {
        const key = `${edge.data(CY_DATA_KEYS.SOURCE)}->${edge.data(CY_DATA_KEYS.TARGET)}`;
        if (edgePairKeys.has(key)) {
          edge.addClass(cls);
          overlayActive.merge(edge);
        }
      });

      const endpointPairs: Array<[string[], string]> = [
        [overlay.endpointFromIds, CY_CLASSES.ENDPOINT_FROM],
        [overlay.endpointToIds, CY_CLASSES.ENDPOINT_TO],
        [overlay.originIds, CY_CLASSES.ENDPOINT_ORIGIN]
      ];
      for (const [ids, epClass] of endpointPairs) {
        for (const id of ids) {
          const resolved = isModulesTab
            ? id
            : resolveOverlayNodeId(id, cy, externalNodeMode, overlay.taskModules);
          cy.getElementById(resolved).addClass(epClass);
        }
      }
      overlayActive.merge(overlayActive.nodes().parents());
    }

    if (!selectedId) {
      if (overlayActive.nonempty()) cy.elements().not(overlayActive).addClass(CY_CLASSES.DIMMED);
      return;
    }

    const sel = cy.getElementById(selectedId);
    if (sel.empty()) {
      if (overlayActive.nonempty()) cy.elements().not(overlayActive).addClass(CY_CLASSES.DIMMED);
      return;
    }

    sel.addClass(CY_CLASSES.SELECTED);
    if (!canvasDimmed) {
      if (overlayActive.nonempty()) {
        cy.elements().not(overlayActive.union(sel)).addClass(CY_CLASSES.DIMMED);
      }
      return;
    }

    const keep = cy.collection().merge(sel).merge(overlayActive);
    if (sel.group() === "nodes") {
      const node = sel as cytoscape.NodeSingular;
      const connectedEdges = node.connectedEdges();
      const outEdges = connectedEdges.filter((e) => e.source().id() === selectedId);
      const inEdges = connectedEdges.filter((e) => e.target().id() === selectedId && e.source().id() !== selectedId);
      const outNodes = outEdges.targets();
      const inNodes = inEdges.sources();

      outEdges.addClass(CY_CLASSES.OUTGOING_HL);
      outNodes.addClass(CY_CLASSES.OUTGOING_HL);
      inEdges.addClass(CY_CLASSES.INCOMING_HL);
      inNodes.addClass(CY_CLASSES.INCOMING_HL);

      keep.merge(connectedEdges).merge(outNodes).merge(inNodes);
      keep.merge(keep.nodes().parents());
    } else if (sel.group() === "edges") {
      const connected = (sel as cytoscape.EdgeSingular).connectedNodes();
      connected.addClass(CY_CLASSES.OUTGOING_HL);
      keep.merge(connected).merge(connected.parents());
    }

    cy.elements().not(keep).addClass(CY_CLASSES.DIMMED);
    keep.removeClass(CY_CLASSES.DIMMED);
  });
}
