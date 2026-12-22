"use client";

// Reports — categorized library (issue #114).
//
// Renders exactly what the backend catalog declares: real report packs with
// the parameters they honour, plus the custom builder entry. No placeholder
// reports: categories grow when an owning module exposes a read contract.

import {
  Banknote,
  Briefcase,
  CalendarDays,
  Clock3,
  SlidersHorizontal,
  Users,
  Wrench,
  type LucideIcon,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import type { ReportCatalog, ReportDefinition } from "../services/reports-api";

const CATEGORY_ICONS: Record<string, LucideIcon> = {
  workforce: Users,
  time: Clock3,
  leave: CalendarDays,
  payroll: Banknote,
  hiring: Briefcase,
};

const PARAMETER_LABELS: Record<string, string> = {
  period: "Date range",
  year: "Year",
  population: "People filters",
};

function ReportCard({
  definition,
  onOpen,
}: {
  definition: ReportDefinition;
  onOpen: (key: string) => void;
}) {
  const Icon = CATEGORY_ICONS[definition.category] ?? Wrench;
  return (
    <Card className="h-full p-0 transition-colors hover:border-primary/40">
      <CardContent className="flex h-full flex-col gap-3 p-4">
        <div className="flex items-start gap-3">
          <span className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-muted text-muted-foreground">
            <Icon className="h-4 w-4" aria-hidden="true" />
          </span>
          <div className="min-w-0">
            <h3 className="text-sm font-semibold">{definition.label}</h3>
            <p className="mt-0.5 text-xs text-muted-foreground">{definition.description}</p>
          </div>
        </div>
        <div className="flex flex-wrap gap-1.5">
          {definition.parameters.length === 0 ? (
            <Badge variant="secondary" className="text-2xs">No filters</Badge>
          ) : (
            definition.parameters.map((parameter) => (
              <Badge key={parameter} variant="secondary" className="text-2xs">
                {PARAMETER_LABELS[parameter] ?? parameter}
              </Badge>
            ))
          )}
          {definition.exportable && (
            <Badge variant="outline" className="text-2xs">CSV export</Badge>
          )}
        </div>
        <div className="mt-auto pt-1">
          <Button type="button" size="sm" variant="outline" onClick={() => onOpen(definition.key)}>
            Open report
          </Button>
        </div>
      </CardContent>
    </Card>
  );
}

export function ReportLibrary({
  catalog,
  hiddenKeys,
  onOpenReport,
  onOpenBuilder,
}: {
  catalog: ReportCatalog;
  /** Report keys the signed-in user cannot use (e.g. payroll without its gate). */
  hiddenKeys?: readonly string[];
  onOpenReport: (key: string) => void;
  onOpenBuilder: () => void;
}) {
  const hidden = new Set(hiddenKeys ?? []);
  return (
    <div className="space-y-4">
      <Card className="border-primary/30 p-0">
        <CardContent className="flex flex-wrap items-center justify-between gap-3 p-4">
          <div className="flex items-start gap-3">
            <span className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-primary/10 text-primary-strong">
              <SlidersHorizontal className="h-4 w-4" aria-hidden="true" />
            </span>
            <div>
              <h3 className="text-sm font-semibold">Build your own report</h3>
              <p className="text-xs text-muted-foreground">
                Pick an entity, columns, filters and a grouping. The server only offers fields it can actually query.
              </p>
            </div>
          </div>
          <Button type="button" size="sm" onClick={onOpenBuilder}>Open builder</Button>
        </CardContent>
      </Card>

      {catalog.categories.map((category) => {
        const reports = category.reports.filter((report) => !hidden.has(report.key));
        if (reports.length === 0) return null;
        return (
          <section key={category.key} className="space-y-3" aria-labelledby={`report-category-${category.key}`}>
            <h2
              id={`report-category-${category.key}`}
              className="text-xs font-semibold uppercase tracking-[0.08em] text-muted-foreground"
            >
              {category.label}
            </h2>
            <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
              {reports.map((definition) => (
                <ReportCard key={definition.key} definition={definition} onOpen={onOpenReport} />
              ))}
            </div>
          </section>
        );
      })}

      <p className="max-w-3xl text-xs text-muted-foreground">{catalog.note}</p>
    </div>
  );
}
