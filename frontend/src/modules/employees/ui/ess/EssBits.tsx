"use client";

// ESS — greeting header and small pieces (chip, quick link, card skeleton).
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { Clock } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/shared/utils/cn";


export function EssGreeting({
  greeting, firstName, todayLabel, children, actions,
}: {
  greeting: string;
  firstName: string;
  todayLabel: string;
  children?: React.ReactNode;
  /** Top-right controls on the greeting header (inbox badge, account avatar). */
  actions?: React.ReactNode;
}) {
  return (
    <header className="flex items-start justify-between gap-3 border-b pb-4">
      <div className="min-w-0 space-y-1.5">
        <h1 className="text-title font-semibold leading-7 tracking-tight">{greeting}, {firstName}</h1>
        <p className="text-sm text-muted-foreground">{todayLabel}</p>
        {children}
      </div>
      {actions && <div className="flex shrink-0 items-center gap-1">{actions}</div>}
    </header>
  );
}

export function Chip({ children, mono }: { children: React.ReactNode; mono?: boolean }) {
  return (
    <span className={cn(
      "inline-flex items-center rounded-full border bg-card px-2.5 py-0.5 text-xs text-muted-foreground",
      mono && "font-mono tracking-wide"
    )}>
      {children}
    </span>
  );
}

export function QuickLink({ icon: Icon, label, onClick }: { icon: typeof Clock; label: string; onClick: () => void }) {
  return (
    <Button
      type="button"
      variant="outline"
      size="sm"
      onClick={onClick}
      className="rounded-full text-xs"
    >
      <Icon className="mr-1.5 h-3.5 w-3.5 text-primary-strong" aria-hidden="true" /> {label}
    </Button>
  );
}

export function CardSkeleton({ className }: { className?: string }) {
  return (
    <Card className={cn("p-0", className)}>
      <CardContent className="space-y-3 p-5">
        <Skeleton className="h-4 w-32" />
        <Skeleton className="h-8 w-24" />
        <Skeleton className="h-3 w-full max-w-48" />
        <Skeleton className="h-3 w-3/4 max-w-40" />
      </CardContent>
    </Card>
  );
}
