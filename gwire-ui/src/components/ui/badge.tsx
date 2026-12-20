import * as React from "react";
import { cva, type VariantProps } from "class-variance-authority";
import { cn } from "@/lib/utils";

const badgeVariants = cva(
  "inline-flex items-center rounded px-1.5 py-0.5 font-mono-tabular text-[11px] font-medium border whitespace-nowrap",
  {
    variants: {
      variant: {
        default: "bg-(--bg-elevated) text-(--text-secondary) border-(--border)",
        observed: "bg-emerald-500/10 text-emerald-700 dark:text-emerald-400 border-emerald-500/30",
        declared: "bg-sky-500/10 text-sky-700 dark:text-sky-400 border-sky-500/30",
        inferred: "bg-amber-500/10 text-amber-700 dark:text-amber-400 border-amber-500/30",
        bridge: "bg-violet-500/10 text-violet-700 dark:text-violet-400 border-violet-500/30",
        direct: "bg-teal-500/10 text-teal-700 dark:text-teal-400 border-teal-500/30",
        transitive: "bg-orange-500/10 text-orange-700 dark:text-orange-400 border-orange-500/30",
        path: "bg-blue-500/10 text-blue-700 dark:text-blue-400 border-blue-500/30"
      }
    },
    defaultVariants: {
      variant: "default"
    }
  }
);

interface BadgeProps
  extends React.HTMLAttributes<HTMLSpanElement>,
    VariantProps<typeof badgeVariants> {}

export function Badge({ className, variant, ...props }: BadgeProps) {
  return <span className={cn(badgeVariants({ variant }), className)} {...props} />;
}
