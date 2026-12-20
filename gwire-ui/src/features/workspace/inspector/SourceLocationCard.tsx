import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Check, Copy, ExternalLink, FileCode2, Info } from "lucide-react";
import { fetchSourceLocation } from "@/api/client";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { EmptyState, Section } from "@/components/data/DataPrimitives";
import { buildIdeHref } from "@/lib/utils";
import { usePrefsStore } from "@/store/prefsStore";
import { useRunsStore } from "@/store/runsStore";
import {
  SOURCE_LOCATION_STATUSES,
  type SourceLocationResult,
  type SourceMatch
} from "@/types";

const sourceCache = new Map<string, SourceLocationResult>();

function normalizeMatches(result: SourceLocationResult): SourceMatch[] {
  if (result.matches && result.matches.length > 0) return result.matches;
  return [
    {
      filePath: result.buildFilePath ?? "",
      absoluteFilePath: result.absoluteFilePath,
      lineNumber: result.lineNumber ?? 1,
      snippet: result.snippet ?? "",
      conventionPluginName:
        result.status === SOURCE_LOCATION_STATUSES.FOUND_IN_CONVENTION_PLUGIN
          ? result.conventionPlugins[0] ?? null
          : null
    }
  ];
}

export function SourceLocationCard({ fromModule, toModule }: { fromModule: string; toModule: string }) {
  const { t } = useTranslation();
  const activeRunId = useRunsStore((s) => s.activeRunId ?? "");
  const ideScheme = usePrefsStore((s) => s.prefs.ideScheme ?? "idea");

  const cacheKey = `${activeRunId}:${fromModule}->${toModule}`;
  const [result, setResult] = useState<SourceLocationResult | null>(
    () => sourceCache.get(cacheKey) ?? null
  );
  const [loading, setLoading] = useState(!sourceCache.has(cacheKey));
  const [error, setError] = useState<string | null>(null);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  useEffect(() => {
    const cached = sourceCache.get(cacheKey);
    if (cached) {
      setResult(cached);
      setLoading(false);
      setError(null);
      return;
    }
    const controller = new AbortController();
    setLoading(true);
    setError(null);
    fetchSourceLocation(fromModule, toModule, controller.signal)
      .then((res) => {
        sourceCache.set(cacheKey, res);
        if (!controller.signal.aborted) {
          setResult(res);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!controller.signal.aborted) {
          setError(err instanceof Error ? err.message : String(err));
          setLoading(false);
        }
      });
    return () => controller.abort();
  }, [cacheKey, fromModule, toModule]);

  const handleCopy = (key: string, text: string) => {
    void navigator.clipboard?.writeText(text).then(() => {
      setCopiedKey(key);
      window.setTimeout(() => setCopiedKey(null), 1400);
    });
  };

  if (loading) return <Section title={t("source.title")} icon={<FileCode2 className="h-3.5 w-3.5" />}><EmptyState description={t("source.loading")} /></Section>;
  if (error || !result) return <Section title={t("source.title")} icon={<FileCode2 className="h-3.5 w-3.5" />}><EmptyState tone="error" description={error ?? t("source.notFound")} /></Section>;
  if (result.status === SOURCE_LOCATION_STATUSES.BUILD_FILE_NOT_FOUND) {
    return <Section title={t("source.title")} icon={<FileCode2 className="h-3.5 w-3.5" />}><EmptyState description={t("source.notFound")} /></Section>;
  }

  if (result.status === SOURCE_LOCATION_STATUSES.DECLARED_VIA_CONVENTION_OR_EXTERNAL) {
    return (
      <Section title={t("source.title")} icon={<Info className="h-3.5 w-3.5" />}>
        <div className="space-y-2 rounded-md border border-(--border) bg-(--bg-elevated) p-3 text-xs">
          <div className="font-medium text-(--text-primary)">{t("source.conventionTitle")}</div>
          <p className="text-(--text-secondary)">
            {t("source.conventionBody", { file: result.buildFilePath ?? "build.gradle.kts" })}
          </p>
          {result.conventionPlugins.length > 0 && (
            <div className="space-y-1">
              <div className="text-(--text-muted)">{t("source.appliedConventions")}</div>
              <div className="flex flex-wrap gap-1">
                {result.conventionPlugins.map((plugin) => (
                  <Badge key={plugin} title={plugin}>
                    {plugin.split(".").pop() ?? plugin}
                  </Badge>
                ))}
              </div>
            </div>
          )}
          {result.buildFilePath && (
            <Button onClick={() => handleCopy("conv-file", result.buildFilePath ?? "")}>
              {copiedKey === "conv-file" ? <Check className="h-3 w-3" /> : <Copy className="h-3 w-3" />}
              {copiedKey === "conv-file" ? t("source.copied") : t("source.copyFile")}
            </Button>
          )}
        </div>
      </Section>
    );
  }

  const matches = normalizeMatches(result);

  return (
    <Section title={t("source.title")} icon={<FileCode2 className="h-3.5 w-3.5" />}>
      <div className="space-y-2">
        {matches.map((match, idx) => {
          const locationLabel = `${match.filePath}:${match.lineNumber}`;
          const ideHref = buildIdeHref(
            ideScheme,
            match.absoluteFilePath ?? match.filePath,
            match.lineNumber
          );
          const itemKey = `${match.filePath}:${match.lineNumber}:${idx}`;

          return (
            <div
              key={itemKey}
              className="space-y-2 rounded-md border border-(--border) bg-(--bg-surface) p-2.5 text-xs"
            >
              {match.conventionPluginName && (
                <Badge variant="declared">
                  {t("source.conventionBadge", {
                    plugin: match.conventionPluginName.split(".").pop() ?? match.conventionPluginName
                  })}
                </Badge>
              )}
              <div className="break-all font-mono-tabular font-medium text-(--text-primary)">
                {locationLabel}
              </div>
              {match.snippet && (
                <pre className="overflow-x-auto rounded border border-(--border) bg-(--bg-elevated) px-2.5 py-1.5 font-mono-tabular text-xs text-emerald-700 dark:text-emerald-300">
                  <code>{match.snippet}</code>
                </pre>
              )}
              <div className="flex flex-wrap gap-1.5">
                <Button onClick={() => handleCopy(itemKey, locationLabel)}>
                  {copiedKey === itemKey ? (
                    <Check className="h-3 w-3" />
                  ) : (
                    <Copy className="h-3 w-3" />
                  )}
                  {copiedKey === itemKey ? t("source.copied") : t("source.copyPathLine")}
                </Button>
                {ideHref && (
                  <a
                    href={ideHref}
                    className="inline-flex h-7 items-center gap-1.5 rounded-md border border-(--border) bg-(--bg-elevated) px-2.5 text-xs font-medium text-(--text-primary) transition-colors hover:border-(--border-strong)"
                  >
                    <ExternalLink className="h-3 w-3" />
                    {t("source.openInIde", {
                      ide: ideScheme === "idea" ? "IntelliJ / Android Studio" : "VS Code"
                    })}
                  </a>
                )}
              </div>
            </div>
          );
        })}
      </div>
    </Section>
  );
}
