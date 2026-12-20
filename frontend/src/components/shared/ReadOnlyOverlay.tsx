"use client";

// ERP ReadOnlyOverlay (ported from @erp/common ui/ReadOnlyOverlay): view-only
// veil with lock/eye/document pattern and a centred read-only pill.

import { Lock, Eye } from "lucide-react";
import { cn } from "@/shared/utils/cn";

export interface ReadOnlyOverlayProps {
  text?: string;
  className?: string;
  visible?: boolean;
  patternOpacity?: number;
  overlayOpacity?: number;
  iconSize?: number;
  patternSpacing?: number;
  variant?: "default" | "subtle" | "prominent";
}

export function ReadOnlyOverlay({
  text = "Read-Only Mode",
  className,
  visible = true,
  patternOpacity = 0.05,
  overlayOpacity = 0.4,
  iconSize = 24,
  patternSpacing = 60,
  variant = "default",
}: ReadOnlyOverlayProps) {
  if (!visible) return null;

  const variantStyles = {
    default: {
      bg: "bg-background/40",
      text: "text-muted-foreground",
      badge: "bg-card/90 text-foreground border-border",
    },
    subtle: {
      bg: "bg-transparent",
      text: "text-muted-foreground/80",
      badge: "bg-card/70 text-muted-foreground border-border",
    },
    prominent: {
      bg: "bg-warning/10",
      text: "text-warning-foreground dark:text-warning",
      badge: "bg-warning-subtle text-warning-foreground dark:text-warning border-warning/40",
    },
  }[variant];

  const iconColor = "#94a3b8";
  const patternSvg = `<svg xmlns="http://www.w3.org/2000/svg" width="${patternSpacing * 3}" height="${patternSpacing * 2}" viewBox="0 0 ${patternSpacing * 3} ${patternSpacing * 2}"><g opacity="${patternOpacity}" fill="none" stroke="${iconColor}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><g transform="translate(${patternSpacing * 0.5 - iconSize / 2}, ${patternSpacing * 0.5 - iconSize / 2})"><path d="M7 11V7a5 5 0 0 1 10 0v4M3 11h18v11H3z"/><circle cx="12" cy="16" r="1.5" fill="${iconColor}"/></g><g transform="translate(${patternSpacing * 1.5 - iconSize / 2}, ${patternSpacing * 0.5 - iconSize / 2})"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8"/><circle cx="12" cy="12" r="3"/></g><g transform="translate(${patternSpacing * 2.5 - iconSize / 2}, ${patternSpacing * 0.5 - iconSize / 2})"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6"/></g></g></svg>`;
  const dataUrl = `data:image/svg+xml,${encodeURIComponent(patternSvg)}`;

  return (
    <div
      className={cn(
        "pointer-events-none absolute inset-0 z-40 flex items-center justify-center overflow-hidden",
        className
      )}
      aria-hidden="true"
      role="presentation"
    >
      <div className={cn("absolute inset-0", variantStyles.bg)} style={{ opacity: overlayOpacity }} />
      <div
        className="absolute inset-0"
        style={{
          backgroundImage: `url("${dataUrl}")`,
          backgroundRepeat: "repeat",
          backgroundSize: `${patternSpacing * 3}px ${patternSpacing * 2}px`,
        }}
      />
      <div
        className={cn(
          "relative flex items-center gap-2 rounded-full border px-4 py-2 shadow-xs backdrop-blur-sm",
          variantStyles.badge
        )}
      >
        <Lock className={cn("h-4 w-4", variantStyles.text)} aria-hidden="true" />
        <span className={cn("text-sm font-medium", variantStyles.text)}>{text}</span>
        <Eye className={cn("h-4 w-4", variantStyles.text)} aria-hidden="true" />
      </div>
    </div>
  );
}
