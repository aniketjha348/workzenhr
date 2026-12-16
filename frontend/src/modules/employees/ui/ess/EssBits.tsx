"use client";

// ESS — greeting header and small pieces (chip, quick link, card skeleton).
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { Clock } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/shared/utils/cn";


export function EssGreeting({
  greeting, firstName, todayLabel, children,
}: {
  greeting: string;
  firstName: string;
  todayLabel: string;
  children?: React.ReactNode;
}) {
  return (
    <div className="space-y-1.5">
      <h1 className="text-xl font-semibold tracking-tight sm:text-2xl">{greeting}, {firstName}</h1>
      <p className="text-sm text-muted-foreground">{todayLabel}</p>
      {children}
    </div>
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
    <button
      onClick={onClick}
      className="inline-flex items-center gap-1.5 rounded-full border bg-card px-3 py-1.5 text-xs font-medium shadow-xs transition-colors hover:bg-muted"
    >
      <Icon className="h-3.5 w-3.5 text-primary" /> {label}
    </button>
  );
}

export function CardSkeleton({ className }: { className?: string }) {
  return (
    <Card className={cn("shadow-xs", className)}>
      <CardContent className="space-y-3 p-6">
        <Skeleton className="h-4 w-32" />
        <Skeleton className="h-8 w-24" />
        <Skeleton className="h-3 w-full max-w-48" />
      </CardContent>
    </Card>
  );
}
