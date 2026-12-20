import { useTranslation } from "react-i18next";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue
} from "@/components/ui/select";
import { formatDurationMs } from "@/lib/utils";
import type { BuildTraceRef } from "@/types";

interface TracePickerSelectProps {
  traces: BuildTraceRef[];
  selectedTraceId: string | null;
  onSelectTrace: (traceId: string) => void;
}

export function TracePickerSelect({
  traces,
  selectedTraceId,
  onSelectTrace
}: TracePickerSelectProps) {
  const { t } = useTranslation();
  if (traces.length === 0) return null;

  const value = selectedTraceId ?? traces[0].traceId;

  return (
    <Select value={value} onValueChange={onSelectTrace}>
      <SelectTrigger className="h-7 w-auto min-w-56 shrink-0 whitespace-nowrap font-mono-tabular text-xs">
        <SelectValue placeholder={t("trace.selectTrace")} />
      </SelectTrigger>
      <SelectContent>
        {traces.map((tr) => {
          const stamp = tr.recordedAt.slice(11, 19);
          const status = tr.succeeded ? t("trace.statusOk") : t("trace.statusFailed");
          return (
            <SelectItem
              key={tr.traceId}
              value={tr.traceId}
              className="whitespace-nowrap font-mono-tabular text-xs"
            >
              {stamp} · {formatDurationMs(tr.wallClockMs)} · CC:{tr.configurationCache} · {status}
            </SelectItem>
          );
        })}
      </SelectContent>
    </Select>
  );
}
