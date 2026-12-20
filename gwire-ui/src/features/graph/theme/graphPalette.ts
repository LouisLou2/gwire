import { CY_CLASSES, cyClass } from "./cyClasses";

export interface GraphPalette {
  isDark: boolean;
  baseFont: number;
  cardBg: string;
  cardBorder: string;
  extBg: string;
  extBorder: string;
  nsBg: string;
  textColor: string;
  mutedText: string;
  labelBg: string;
  idleEdge: string;
  focusStroke: string;
  outgoingColor: string;
  incomingColor: string;
}

export function buildGraphPalette(theme: "light" | "dark", fontScale: number): GraphPalette {
  const isDark = theme === "dark";
  return {
    isDark,
    baseFont: Number(((13 * fontScale) / 100).toFixed(1)),
    cardBg: isDark ? "#18181b" : "#ffffff",
    cardBorder: isDark ? "#3f3f46" : "#d4d4d8",
    extBg: isDark ? "#111113" : "#f4f4f5",
    extBorder: "#71717a",
    nsBg: isDark ? "#09090b" : "#fafafa",
    textColor: isDark ? "#fafafa" : "#09090b",
    mutedText: isDark ? "#a1a1aa" : "#52525b",
    labelBg: isDark ? "#18181b" : "#ffffff",
    idleEdge: isDark ? "#a1a1aa" : "#71717a",
    focusStroke: isDark ? "#fafafa" : "#09090b",
    outgoingColor: isDark ? "#60a5fa" : "#2563eb",
    incomingColor: isDark ? "#fbbf24" : "#d97706"
  };
}

function pairHighlightRules(cls: string, color: string, nodeBorderWidth: number, zIndex: number) {
  return [
    {
      selector: `node${cls}`,
      style: { opacity: 1, "border-color": color, "border-width": nodeBorderWidth, "z-index": zIndex }
    },
    {
      selector: `edge${cls}`,
      style: {
        opacity: 1,
        "line-color": color,
        "target-arrow-color": color,
        width: 2.8,
        "z-index": zIndex
      }
    }
  ];
}

export function buildStateHighlightRules(p: GraphPalette) {
  const { isDark, focusStroke, outgoingColor, incomingColor } = p;
  return [
    { selector: cyClass(CY_CLASSES.DIMMED), style: { opacity: 0.16 } },
    {
      selector: `node${cyClass(CY_CLASSES.HOVER_ACCENT)}`,
      style: { opacity: 1, "border-color": focusStroke, "border-width": 2.2, "z-index": 22 }
    },
    {
      selector: `edge${cyClass(CY_CLASSES.HOVER_ACCENT)}`,
      style: { opacity: 1, width: 2.5, "z-index": 22 }
    },
    ...pairHighlightRules(cyClass(CY_CLASSES.OUTGOING_HL), outgoingColor, 2.2, 26),
    ...pairHighlightRules(cyClass(CY_CLASSES.INCOMING_HL), incomingColor, 2.2, 26),
    ...pairHighlightRules(cyClass(CY_CLASSES.WHY_HL), outgoingColor, 2.4, 26),
    ...pairHighlightRules(cyClass(CY_CLASSES.BLAST_HL), incomingColor, 2.4, 26),
    {
      selector: `node${cyClass(CY_CLASSES.ENDPOINT_FROM)}`,
      style: {
        opacity: 1,
        "background-color": isDark ? "#172554" : "#dbeafe",
        "border-color": outgoingColor,
        "border-width": 3,
        "underlay-color": outgoingColor,
        "underlay-padding": 5,
        "underlay-opacity": 0.24,
        "z-index": 29
      }
    },
    {
      selector: `node${cyClass(CY_CLASSES.ENDPOINT_TO)}`,
      style: {
        opacity: 1,
        "background-color": isDark ? "#1e1b4b" : "#e0e7ff",
        "border-color": isDark ? "#818cf8" : "#4f46e5",
        "border-width": 3,
        "underlay-color": isDark ? "#818cf8" : "#4f46e5",
        "underlay-padding": 5,
        "underlay-opacity": 0.24,
        "z-index": 29
      }
    },
    {
      selector: `node${cyClass(CY_CLASSES.ENDPOINT_ORIGIN)}`,
      style: {
        opacity: 1,
        "background-color": isDark ? "#431407" : "#ffedd5",
        "border-color": incomingColor,
        "border-width": 3,
        "underlay-color": incomingColor,
        "underlay-padding": 5,
        "underlay-opacity": 0.24,
        "z-index": 29
      }
    },
    {
      selector: `node${cyClass(CY_CLASSES.SELECTED)}`,
      style: {
        opacity: 1,
        "border-color": focusStroke,
        "border-width": 2.8,
        "underlay-color": focusStroke,
        "underlay-padding": 4,
        "underlay-opacity": 0.14,
        "z-index": 30
      }
    },
    {
      selector: `edge${cyClass(CY_CLASSES.SELECTED)}`,
      style: {
        opacity: 1,
        "line-color": focusStroke,
        "target-arrow-color": focusStroke,
        width: 3.1,
        "z-index": 30
      }
    },
    {
      selector: `node${cyClass(CY_CLASSES.DIFF_ADDED)}`,
      style: {
        "border-color": isDark ? "#34d399" : "#059669",
        "background-color": isDark ? "#052e16" : "#ecfdf5",
        "border-width": 2.2
      }
    },
    {
      selector: `edge${cyClass(CY_CLASSES.DIFF_ADDED)}`,
      style: {
        opacity: 0.9,
        "line-color": isDark ? "#34d399" : "#059669",
        "target-arrow-color": isDark ? "#34d399" : "#059669"
      }
    },
    {
      selector: `node${cyClass(CY_CLASSES.DIFF_REMOVED)}`,
      style: {
        "border-color": isDark ? "#fb7185" : "#e11d48",
        "background-color": isDark ? "#4c0519" : "#fff1f2",
        "border-style": "dashed",
        "border-width": 2.2
      }
    },
    {
      selector: `edge${cyClass(CY_CLASSES.DIFF_REMOVED)}`,
      style: {
        opacity: 0.9,
        "line-color": isDark ? "#fb7185" : "#e11d48",
        "target-arrow-color": isDark ? "#fb7185" : "#e11d48",
        "line-style": "dashed"
      }
    },
    {
      selector: `node${cyClass(CY_CLASSES.DIFF_MODIFIED)}`,
      style: {
        "border-color": isDark ? "#fbbf24" : "#d97706",
        "background-color": isDark ? "#451a03" : "#fffbeb",
        "border-width": 2.2
      }
    },
    { selector: `node${cyClass(CY_CLASSES.DIFF_UNCHANGED)}`, style: { opacity: 0.45 } },
    { selector: `edge${cyClass(CY_CLASSES.DIFF_UNCHANGED)}`, style: { opacity: 0.22 } }
  ];
}
