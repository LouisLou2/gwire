import * as React from "react";
import { Slot } from "@radix-ui/react-slot";
import { cva, type VariantProps } from "class-variance-authority";
import { cn } from "@/lib/utils";

const buttonVariants = cva(
  "inline-flex items-center justify-center gap-1.5 whitespace-nowrap rounded-md text-xs font-medium transition-colors focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-(--ring) disabled:pointer-events-none disabled:opacity-45 border cursor-pointer select-none",
  {
    variants: {
      variant: {
        default:
          "bg-(--bg-surface) text-(--text-primary) border-(--border) hover:bg-(--bg-elevated) hover:border-(--border-strong)",
        primary:
          "bg-(--accent) text-(--accent-fg) border-(--accent) hover:opacity-90",
        subtle:
          "bg-(--bg-elevated) text-(--text-primary) border-(--border) hover:bg-(--bg-hover)",
        ghost:
          "bg-transparent border-transparent text-(--text-muted) hover:bg-(--bg-elevated) hover:text-(--text-primary)"
      },
      size: {
        sm: "h-7 px-2.5 text-xs",
        md: "h-8 px-3 text-xs",
        icon: "h-7 w-7 p-0"
      }
    },
    defaultVariants: {
      variant: "default",
      size: "sm"
    }
  }
);

interface ButtonProps
  extends React.ButtonHTMLAttributes<HTMLButtonElement>,
    VariantProps<typeof buttonVariants> {
  asChild?: boolean;
}

export const Button = React.forwardRef<HTMLButtonElement, ButtonProps>(
  ({ className, variant, size, asChild = false, ...props }, ref) => {
    const Comp = asChild ? Slot : "button";
    return <Comp ref={ref} className={cn(buttonVariants({ variant, size, className }))} {...props} />;
  }
);
Button.displayName = "Button";
