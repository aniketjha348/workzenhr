"use client";

// Reports — one parameter bar for every report (issue #114).
//
// The catalog declares what each report actually accepts, so this renders
// exactly those controls (period / year / population) and never implies a
// filter the backend ignores. The export button lives here too, using the
// same parameters as the on-screen view (one parameter/export contract).

import { format, subDays } from "date-fns";
import { ArrowLeft } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Segmented } from "@/components/shared/SegmentedTabs";
import { EMPLOYMENT_TYPES } from "@/shared/constants/app-constants";
import { todayStr } from "@/shared/utils/format";
import type { ReportDefinition, ReportParams } from "../services/reports-api";
import { ExportButton } from "./ReportsShared";

export interface OrgOption {
  id: string;
  name: string;
}

const ALL = "__all__";

function SelectField({
  id,
  label,
  value,
  onChange,
  options,
  placeholder,
}: {
  id: string;
  label: string;
  value: string;
  onChange: (value: string) => void;
  options: { value: string; label: string }[];
  placeholder: string;
}) {
  return (
    <div className="space-y-1.5">
      <Label htmlFor={id} className="text-xs text-muted-foreground">
        {label}
      </Label>
      <Select value={value || ALL} onValueChange={(next) => onChange(next === ALL ? "" : next)}>
        <SelectTrigger id={id} className="h-9 w-full min-w-40 bg-card sm:w-auto">
          <SelectValue placeholder={placeholder} />
        </SelectTrigger>
        <SelectContent>
          <SelectItem value={ALL}>{placeholder}</SelectItem>
          {options.map((option) => (
            <SelectItem key={option.value} value={option.value}>
              {option.label}
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    </div>
  );
}

export function ReportParameterBar({
  definition,
  params,
  onChange,
  departments,
  locations,
  exportUrl,
  exportFilename,
  onBack,
}: {
  definition: ReportDefinition;
  params: ReportParams;
  onChange: (patch: Partial<ReportParams>) => void;
  departments: OrgOption[];
  locations: OrgOption[];
  exportUrl: string;
  exportFilename: string;
  onBack?: () => void;
}) {
  const parameters = definition.parameters ?? [];
  const supports = (parameter: string) => parameters.includes(parameter as never);
  const currentYear = new Date().getFullYear();
  const years = [currentYear, currentYear - 1, currentYear - 2].map((year) => ({
    value: String(year),
    label: String(year),
  }));
  const applyPreset = (days: number) => {
    onChange({
      from: format(subDays(new Date(), days - 1), "yyyy-MM-dd"),
      to: todayStr(),
    });
  };

  return (
    <Card className="p-0">
      <CardContent className="space-y-4 p-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="min-w-0">
            {onBack && (
              <Button type="button" variant="ghost" size="sm" className="-ml-2 mb-1 h-7 px-2" onClick={onBack}>
                <ArrowLeft className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Report library
              </Button>
            )}
            <h2 className="text-sm font-semibold">{definition.label}</h2>
            <p className="text-xs text-muted-foreground">{definition.description}</p>
          </div>
          {definition.exportable && (
            <ExportButton url={exportUrl} filename={exportFilename} />
          )}
        </div>

        <div className="flex flex-wrap items-end gap-3">
          {supports("period") && (
            <>
              <div className="space-y-1.5">
                <Label htmlFor="reports-from" className="text-xs text-muted-foreground">
                  From
                </Label>
                <Input
                  id="reports-from"
                  type="date"
                  max={params.to}
                  value={params.from}
                  onChange={(event) => onChange({ from: event.target.value })}
                  className="h-9 bg-card max-sm:min-h-11"
                />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="reports-to" className="text-xs text-muted-foreground">
                  To
                </Label>
                <Input
                  id="reports-to"
                  type="date"
                  min={params.from}
                  value={params.to}
                  onChange={(event) => onChange({ to: event.target.value })}
                  className="h-9 bg-card max-sm:min-h-11"
                />
              </div>
              <div className="flex items-center gap-1.5 pb-0.5" role="group" aria-label="Quick date range presets">
                <Button type="button" variant="outline" size="sm" onClick={() => applyPreset(7)}>7d</Button>
                <Button type="button" variant="outline" size="sm" onClick={() => applyPreset(30)}>30d</Button>
                <Button type="button" variant="outline" size="sm" onClick={() => applyPreset(90)}>90d</Button>
              </div>
            </>
          )}

          {supports("year") && (
            <div className="space-y-1.5">
              <span id="reports-year-label" className="block text-xs text-muted-foreground">Year</span>
              <Segmented
                aria-labelledby="reports-year-label"
                value={params.year}
                onChange={(value) => onChange({ year: value })}
                options={years}
              />
            </div>
          )}

          {supports("population") && (
            <>
              <SelectField
                id="reports-department"
                label="Department"
                value={params.departmentId}
                onChange={(value) => onChange({ departmentId: value })}
                options={departments.map((department) => ({ value: department.id, label: department.name }))}
                placeholder="All departments"
              />
              <SelectField
                id="reports-location"
                label="Location"
                value={params.locationId}
                onChange={(value) => onChange({ locationId: value })}
                options={locations.map((location) => ({ value: location.id, label: location.name }))}
                placeholder="All locations"
              />
              <SelectField
                id="reports-employment-type"
                label="Employment type"
                value={params.employmentType}
                onChange={(value) => onChange({ employmentType: value })}
                options={EMPLOYMENT_TYPES.map((type) => ({ value: type, label: type.replace(/_/g, " ") }))}
                placeholder="All types"
              />
            </>
          )}
        </div>

        {supports("period") && params.from > params.to && (
          <p role="alert" className="text-xs text-danger">&quot;From&quot; must be before &quot;to&quot;.</p>
        )}
        {!supports("population") && (
          <p className="text-xs text-muted-foreground">
            {definition.key === "payroll"
              ? "Payroll totals are per run for the whole workspace, so department/location/type filters do not apply."
              : "This report is built from candidate records, not employee records, so people filters do not apply."}
          </p>
        )}
      </CardContent>
    </Card>
  );
}
