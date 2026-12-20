import type cytoscape from "cytoscape";
import { CY_EDGE_KINDS, CY_NODE_KINDS, EDGE_TYPES } from "@/types";
import {
  CY_CLASSES,
  CY_DATA_KEYS,
  cyClass,
  cyEdgeKindSelector,
  cyNodeKindSelector
} from "./cyClasses";
import { buildGraphPalette, buildStateHighlightRules } from "./graphPalette";

export function buildCytoscapeStyles(
  theme: "light" | "dark",
  fontScale: number
): cytoscape.StylesheetJson {
  const p = buildGraphPalette(theme, fontScale);
  const { isDark, baseFont, cardBg, cardBorder, extBg, extBorder, nsBg, textColor, mutedText, labelBg, idleEdge } = p;

  const baseRules = [
    {
      selector: "node",
      style: {
        shape: "round-rectangle",
        label: `data(${CY_DATA_KEYS.LABEL})`,
        "font-family": "ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace",
        "font-size": baseFont,
        "font-weight": 500,
        color: textColor,
        "text-valign": "center",
        "text-halign": "center",
        "text-wrap": "ellipsis",
        "text-max-width": "240px",
        "min-zoomed-font-size": 7,
        "background-color": cardBg,
        "border-color": cardBorder,
        "border-width": 1.5,
        padding: "8px"
      }
    },
    {
      selector: `node[${CY_DATA_KEYS.CARD_WIDTH}][${CY_DATA_KEYS.CARD_HEIGHT}]`,
      style: {
        width: `data(${CY_DATA_KEYS.CARD_WIDTH})`,
        height: `data(${CY_DATA_KEYS.CARD_HEIGHT})`
      }
    },
    {
      selector: `${cyNodeKindSelector(CY_NODE_KINDS.NAMESPACE)}:parent`,
      style: {
        "background-color": nsBg,
        "background-opacity": 0.68,
        "border-color": isDark ? "#52525b" : cardBorder,
        "border-style": "dashed",
        "border-width": 1.4,
        "text-valign": "top",
        "text-halign": "left",
        "text-margin-y": 14,
        "text-margin-x": 10,
        "font-size": Math.max(11, baseFont - 1),
        color: isDark ? "#d4d4d8" : mutedText,
        padding: "20px",
        width: "label",
        height: "label"
      }
    },
    {
      selector: cyClass(CY_CLASSES.NAMESPACE_COLLAPSED),
      style: { "background-color": extBg, "border-color": cardBorder, "border-style": "dashed", "border-width": 1.75 }
    },
    {
      selector: `${cyNodeKindSelector(CY_NODE_KINDS.MODULE)}[${CY_DATA_KEYS.EXPORTED_SURFACE} > 0]`,
      style: { "background-color": isDark ? "#1c1c21" : "#fafafa" }
    },
    {
      selector: `${cyNodeKindSelector(CY_NODE_KINDS.MODULE)}[${CY_DATA_KEYS.ENTRY_ROOT_COUNT} > 0]`,
      style: { "border-width": 2.2 }
    },
    {
      selector: cyClass(CY_CLASSES.LIFECYCLE_ANCHOR),
      style: { "background-color": extBg, "border-style": "dashed", color: mutedText }
    },
    {
      selector: `${cyNodeKindSelector(CY_NODE_KINDS.TASK)}[?${CY_DATA_KEYS.IS_EXTERNAL}]`,
      style: {
        "background-color": extBg,
        "border-color": extBorder,
        "border-style": "dashed",
        "font-style": "italic",
        color: mutedText
      }
    },
    {
      selector: `${cyNodeKindSelector(CY_NODE_KINDS.TASK)}[?${CY_DATA_KEYS.IS_REQUESTED_ROOT}]`,
      style: { "border-width": 2.3 }
    },
    {
      selector: cyNodeKindSelector(CY_NODE_KINDS.STUB),
      style: {
        shape: "cut-rectangle",
        "background-color": extBg,
        "border-color": extBorder,
        "border-style": "dashed",
        "border-width": 1.6,
        color: mutedText
      }
    },
    {
      selector: "edge",
      style: {
        "curve-style": "straight",
        "edge-distances": "node-position",
        "target-arrow-shape": "triangle",
        "arrow-scale": 0.84,
        width: `data(${CY_DATA_KEYS.EDGE_WIDTH})`,
        "line-color": idleEdge,
        "target-arrow-color": idleEdge,
        opacity: isDark ? 0.64 : 0.66
      }
    },
    {
      selector: `edge[${CY_DATA_KEYS.ELK_CURVE_STYLE} = "segments"]`,
      style: {
        "curve-style": "segments",
        "segment-distances": `data(${CY_DATA_KEYS.ELK_DISTANCES})`,
        "segment-weights": `data(${CY_DATA_KEYS.ELK_WEIGHTS})`,
        "edge-distances": "node-position"
      }
    },
    {
      selector: cyClass(CY_CLASSES.DRAGGED_EDGE),
      // Plain taxi + intersection distances avoids Cytoscape 3.35 badLine (inside-node turn) and round-taxi NaN arcs.
      style: {
        "curve-style": "taxi",
        "edge-distances": "intersection",
        "taxi-direction": "auto",
        "taxi-turn": "50%"
      }
    },
    {
      selector: `${cyEdgeKindSelector(CY_EDGE_KINDS.TASK)}[${CY_DATA_KEYS.EDGE_TYPE} = "${EDGE_TYPES.ARTIFACT_BRIDGE}"], ${cyEdgeKindSelector(CY_EDGE_KINDS.STUB)}[${CY_DATA_KEYS.EDGE_TYPE} = "${EDGE_TYPES.ARTIFACT_BRIDGE}"]`,
      style: { "line-color": isDark ? "#10b981" : "#059669", "target-arrow-color": isDark ? "#10b981" : "#059669", opacity: isDark ? 0.62 : 0.72 }
    },
    {
      selector: `${cyEdgeKindSelector(CY_EDGE_KINDS.TASK)}[${CY_DATA_KEYS.EDGE_TYPE} = "${EDGE_TYPES.TRANSFORM_BRIDGE}"], ${cyEdgeKindSelector(CY_EDGE_KINDS.STUB)}[${CY_DATA_KEYS.EDGE_TYPE} = "${EDGE_TYPES.TRANSFORM_BRIDGE}"]`,
      style: { "line-color": isDark ? "#8b5cf6" : "#7c3aed", "target-arrow-color": isDark ? "#8b5cf6" : "#7c3aed", opacity: isDark ? 0.68 : 0.78 }
    },
    {
      selector: `${cyEdgeKindSelector(CY_EDGE_KINDS.TASK)}[${CY_DATA_KEYS.EDGE_TYPE} = "${EDGE_TYPES.EXPLICIT_DEPENDS}"], ${cyEdgeKindSelector(CY_EDGE_KINDS.TASK)}[${CY_DATA_KEYS.EDGE_TYPE} = "${EDGE_TYPES.ORDERING_ONLY}"]`,
      style: { "line-color": isDark ? "#38bdf8" : "#0284c7", "target-arrow-color": isDark ? "#38bdf8" : "#0284c7", opacity: isDark ? 0.54 : 0.65 }
    },
    {
      selector: `${cyEdgeKindSelector(CY_EDGE_KINDS.MODULE)}[!${CY_DATA_KEYS.IS_DIRECT}]`,
      style: { "line-style": "dashed", opacity: isDark ? 0.42 : 0.52 }
    },
    {
      selector: `edge[?${CY_DATA_KEYS.SHOW_EDGE_LABEL}]`,
      style: {
        label: `data(${CY_DATA_KEYS.EDGE_LABEL})`,
        "font-family": "ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace",
        "font-size": Math.max(11, Number((baseFont - 0.5).toFixed(1))),
        "font-weight": 600,
        color: isDark ? "#f4f4f5" : "#27272a",
        "text-background-color": labelBg,
        "text-background-opacity": 1,
        "text-background-padding": "4px",
        "text-background-shape": "roundrectangle",
        "text-border-width": 1,
        "text-border-opacity": isDark ? 0.9 : 0.72,
        "text-border-color": isDark ? "#52525b" : "#a1a1aa",
        "min-zoomed-font-size": 8
      }
    }
  ];

  return [...baseRules, ...buildStateHighlightRules(p)] as unknown as cytoscape.StylesheetJson;
}
