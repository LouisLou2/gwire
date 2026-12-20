import assert from "node:assert/strict";
import { Buffer } from "node:buffer";
import fs from "node:fs";
import { stripTypeScriptTypes } from "node:module";
import path from "node:path";
import process from "node:process";

const ROOT = path.resolve(import.meta.dirname, "..");
const SRC_DIR = path.join(ROOT, "src");
const MAX_LINES_PER_TS_FILE = 400;
const MAX_FILES_PER_DIR = 10;

const dirFileCounts = new Map();

function collectSourceFiles(dir) {
  const out = [];
  let directCount = 0;
  for (const ent of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, ent.name);
    if (ent.isDirectory()) {
      out.push(...collectSourceFiles(full));
    } else if (/\.(ts|tsx|css)$/.test(ent.name)) {
      directCount += 1;
      out.push(full);
    }
  }
  if (directCount > 0) {
    const relDir = path.relative(SRC_DIR, dir).replaceAll(path.sep, "/") || "<src>";
    dirFileCounts.set(relDir, directCount);
  }
  return out;
}

const files = collectSourceFiles(SRC_DIR).sort();
const byRel = new Map(
  files.map((p) => [path.relative(SRC_DIR, p).replaceAll(path.sep, "/"), fs.readFileSync(p, "utf8")])
);
const errors = [];

// 0. File & directory structural hygiene limits
for (const [relDir, count] of dirFileCounts.entries()) {
  if (count > MAX_FILES_PER_DIR) {
    errors.push(`Directory "${relDir}" has ${count} files (max ${MAX_FILES_PER_DIR})`);
  }
}

for (const [rel, content] of byRel.entries()) {
  if (!/\.(ts|tsx)$/.test(rel)) continue;
  const lineCount = content.split(/\r?\n/).length;
  if (lineCount > MAX_LINES_PER_TS_FILE) {
    errors.push(`File "${rel}" has ${lineCount} lines (max ${MAX_LINES_PER_TS_FILE})`);
  }
}

// 1. Constant-ness lint outside canonical registries
const CY_RAW_CLASSES = [
  "selected-el",
  "dimmed",
  "hover-accent",
  "outgoing-hl",
  "incoming-hl",
  "dragged-edge",
  "lifecycle-anchor",
  "ns-collapsed",
  "why-hl",
  "blast-hl",
  "endpoint-from",
  "endpoint-to",
  "endpoint-origin",
  "diff-added",
  "diff-removed",
  "diff-modified",
  "diff-unchanged"
];

for (const [rel, content] of byRel.entries()) {
  if (!/\.(ts|tsx)$/.test(rel)) continue;
  const lines = content.split(/\r?\n/);
  lines.forEach((line, idx) => {
    const trimmed = line.trim();
    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return;
    const isImport = /^\s*import\b/.test(line);

    if (rel !== "lib/entityIds.ts") {
      for (const prefix of ["stub::", "ns::", "diff-module::", "diff-task::", "diff-mod::"]) {
        if (line.includes(`"${prefix}`) || line.includes(`\`${prefix}`)) {
          errors.push(`Bare ID prefix "${prefix}" outside entityIds.ts at ${rel}:${idx + 1}`);
        }
      }
    }
    if (rel !== "api/routes.ts" && !isImport) {
      if (/["'`]\/api\//.test(line)) {
        errors.push(`Bare "/api/" route literal outside api/routes.ts at ${rel}:${idx + 1}`);
      }
    }
    if (rel !== "features/graph/theme/cyClasses.ts" && !rel.startsWith("types/")) {
      for (const cls of CY_RAW_CLASSES) {
        if (line.includes(`"${cls}"`) || line.includes(`'${cls}'`)) {
          errors.push(`Bare Cytoscape class "${cls}" outside cyClasses.ts at ${rel}:${idx + 1}`);
        }
      }
    }
  });
}

// 2. Registry round-trip assertions on src/lib/entityIds.ts
async function verifyEntityIdRoundTrips() {
  const raw = byRel.get("lib/entityIds.ts");
  assert.ok(raw, "Missing src/lib/entityIds.ts");
  const stubbed = raw.replace(
    /import\s*\{[\s\S]*?}\s*from\s*"@\/types";/,
    'const DOCUMENT_TAB_KINDS = { MODULES: "modules", MODULE_TASKS: "module-tasks", WHY_PATH: "why-path", BLAST_RADIUS: "blast-radius", DIFF: "diff" };'
  );
  const js = stripTypeScriptTypes(stubbed, { mode: "strip" });
  const mod = await import(`data:text/javascript;base64,${Buffer.from(js).toString("base64")}`);

  assert.equal(mod.stubNodeId(":core:model"), "stub:::core:model");
  assert.equal(mod.namespaceNodeId(":feature"), "ns:::feature");
  assert.equal(mod.moduleEdgeId(":app", ":core:data"), "mod-edge:::app->:core:data");
  assert.equal(mod.diffModuleEdgeId(":app", ":core:data", "added"), "diff-mod::added:::app->:core:data");
  assert.equal(
    mod.diffTaskEdgeId(":app:compile", ":core:jar", "ARTIFACT_BRIDGE", "removed"),
    "diff-task::removed:::app:compile->:core:jar::ARTIFACT_BRIDGE"
  );
  assert.equal(mod.moduleOfTaskPath(":core:model:compileKotlin"), ":core:model");
  assert.equal(mod.moduleOfTaskPath(":clean"), ":");
}

await verifyEntityIdRoundTrips();

// 3. Reachable file-level import graph from main.tsx and elkLayout.worker.ts
function resolveImport(fromRel, spec) {
  let candidateBase;
  if (spec.startsWith("@/")) candidateBase = spec.slice(2);
  else if (spec.startsWith(".")) {
    candidateBase = path.posix.normalize(path.posix.join(path.posix.dirname(fromRel), spec));
  } else return null;

  for (const ext of ["", ".ts", ".tsx", ".css", "/index.ts", "/index.tsx"]) {
    const key = candidateBase + ext;
    if (byRel.has(key)) return key;
  }
  return null;
}

const visited = new Set();
const stack = ["main.tsx", "features/graph/elk/elkLayout.worker.ts"];
const importRegex =
  /(?:from|import|@import)\s*["']([^"']+)["']|import\(\s*["']([^"']+)["']\s*\)|new\s+URL\(\s*["']([^"']+)["']/g;

while (stack.length > 0) {
  const cur = stack.pop();
  if (!cur || visited.has(cur) || !byRel.has(cur)) continue;
  visited.add(cur);
  const src = byRel.get(cur);
  for (const m of src.matchAll(importRegex)) {
    const spec = m[1] || m[2] || m[3];
    const resolved = resolveImport(cur, spec);
    if (resolved && !visited.has(resolved)) stack.push(resolved);
  }
}

for (const rel of byRel.keys()) {
  if (!visited.has(rel)) {
    errors.push(`Orphaned unreferenced source file under src/: ${rel}`);
  }
}

// 4. i18n parity & dead-key audit across domain locale files
const I18N_DOMAINS = [
  ["common", "commonEn", "commonZh"],
  ["workspace", "workspaceEn", "workspaceZh"],
  ["diagnostics", "diagnosticsEn", "diagnosticsZh"],
  ["inspector", "inspectorEn", "inspectorZh"],
  ["trace", "traceEn", "traceZh"]
];

function evalLocale(rel, varName) {
  const raw = byRel.get(rel);
  assert.ok(raw, `Missing locale slice src/${rel}`);
  const expr = raw
    .replace(new RegExp(`^export\\s+const\\s+${varName}\\s*=\\s*`), "(")
    .replace(/as const;\s*$/, ");");
  return new Function(`return ${expr}`)();
}

function flattenKeys(obj, prefix = "") {
  const out = [];
  for (const [k, v] of Object.entries(obj)) {
    const next = prefix ? `${prefix}.${k}` : k;
    if (v && typeof v === "object") out.push(...flattenKeys(v, next));
    else out.push(next);
  }
  return out;
}

const enKeys = new Set();
const zhKeys = new Set();
const enTopNamespaces = new Map();
const zhTopNamespaces = new Map();
for (const [domain, enVar, zhVar] of I18N_DOMAINS) {
  const enObj = evalLocale(`i18n/en/${domain}.ts`, enVar);
  const zhObj = evalLocale(`i18n/zh-CN/${domain}.ts`, zhVar);
  for (const ns of Object.keys(enObj)) {
    if (enTopNamespaces.has(ns)) {
      errors.push(`Duplicate i18n top-level namespace "${ns}" in en/${enTopNamespaces.get(ns)}.ts and en/${domain}.ts`);
    }
    enTopNamespaces.set(ns, domain);
  }
  for (const ns of Object.keys(zhObj)) {
    if (zhTopNamespaces.has(ns)) {
      errors.push(`Duplicate i18n top-level namespace "${ns}" in zh-CN/${zhTopNamespaces.get(ns)}.ts and zh-CN/${domain}.ts`);
    }
    zhTopNamespaces.set(ns, domain);
  }
  for (const k of flattenKeys(enObj)) enKeys.add(k);
  for (const k of flattenKeys(zhObj)) zhKeys.add(k);
}

for (const k of enKeys) {
  if (!zhKeys.has(k)) errors.push(`i18n key missing in zh-CN: ${k}`);
}
for (const k of zhKeys) {
  if (!enKeys.has(k)) errors.push(`i18n key missing in en: ${k}`);
}

const codeCorpus = Array.from(byRel.entries())
  .filter(([rel]) => !rel.startsWith("i18n/") && /\.(ts|tsx)$/.test(rel))
  .map(([, c]) => c)
  .join("\n");

// Verify every literal t("...") call exists in the merged locale dictionaries
const tCallRegex = /\bt\(\s*["']([a-zA-Z0-9_.-]+)["']/g;
for (const [rel, content] of byRel.entries()) {
  if (rel.startsWith("i18n/") || !/\.(ts|tsx)$/.test(rel)) continue;
  for (const m of content.matchAll(tCallRegex)) {
    const key = m[1];
    if (!enKeys.has(key) || !zhKeys.has(key)) {
      errors.push(`Missing i18n key referenced by t("${key}") in ${rel}`);
    }
  }
}

for (const k of enKeys) {
  if (!codeCorpus.includes(`"${k}"`) && !codeCorpus.includes(`'${k}'`)) {
    errors.push(`Unused i18n key: ${k}`);
  }
}

if (errors.length > 0) {
  console.error(`Hygiene check failed (${errors.length} issue(s)):`);
  for (const err of errors) console.error(`  - ${err}`);
  process.exit(1);
}

console.log(
  `check:hygiene OK (${byRel.size} source files across ${dirFileCounts.size} dirs <= ${MAX_LINES_PER_TS_FILE} LOC / <= ${MAX_FILES_PER_DIR} files, ${enKeys.size} i18n keys verified)`
);
