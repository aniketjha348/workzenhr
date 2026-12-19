"use client";

// Reports — custom report builder (issue #114).
//
// Entity -> columns (or group-by + aggregate) -> filters -> run/export/save.
// Every option comes from GET /builder/entities (the backend allowlist), so
// the UI cannot offer a field the server would reject. Export is server-side
// and audited; it is disabled for truncated results because the export
// contract requires the complete filtered dataset.

import { useMemo, useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Play, Save, SlidersHorizontal, Sparkles } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Checkbox } from "@/components/ui/checkbox";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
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
import { DataTable, type Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { EmptyState } from "@/components/shared/EmptyState";
import { MutButton } from "@/components/shared/MutButton";
import {
  createSavedReport,
  exportCustomReport,
  fetchBuilderMetadata,
  runCustomReport,
  type CustomReportFilter,
  type CustomReportRequest,
  type CustomReportResult,
  type CustomReportRow,
  type ReportEntity,
  type ReportEntityField,
} from "../services/reports-api";
import { canExportResult, emptyRequest, exportBlockedReason, shareRoleLabel } from "./report-parameters";

type View = "detail" | "grouped";

const NO_GROUP = "__none__";

/** Operators that make sense per field type (the backend re-checks). */
function operatorsFor(field: ReportEntityField | undefined, all: string[]): string[] {
  if (!field) return all;
  const textOnly = ["CONTAINS", "STARTS_WITH"];
  return all.filter((operator) =>
    field.type === "TEXT" || !textOnly.includes(operator),
  );
}

function OperatorLabel({ operator }: { operator: string }) {
  const labels: Record<string, string> = {
    EQ: "equals",
    NEQ: "not equals",
    CONTAINS: "contains",
    STARTS_WITH: "starts with",
    IN: "is any of",
    GT: "greater than",
    GTE: "at least",
    LT: "less than",
    LTE: "at most",
    BETWEEN: "between",
    IS_NULL: "is empty",
    IS_NOT_NULL: "is not empty",
  };
  return <>{labels[operator] ?? operator}</>;
}

function needsValue(operator: string): boolean {
  return operator !== "IS_NULL" && operator !== "IS_NOT_NULL";
}

function FilterRow({
  filter,
  entity,
  operators,
  onChange,
  onRemove,
}: {
  filter: CustomReportFilter;
  entity: ReportEntity;
  operators: string[];
  onChange: (next: CustomReportFilter) => void;
  onRemove: () => void;
}) {
  const fields = entity.fields.filter((field) => field.filterable);
  const field = fields.find((candidate) => candidate.key === filter.field);
  const available = operatorsFor(field, operators);
  return (
    <div className="flex flex-wrap items-end gap-2 rounded-md border p-2.5">
      <div className="space-y-1">
        <Label className="text-2xs text-muted-foreground">Field</Label>
        <Select
          value={filter.field}
          onValueChange={(value) => onChange({ ...filter, field: value, operator: "EQ", value: "", valueTo: null })}
        >
          <SelectTrigger className="h-8 w-44 bg-card"><SelectValue placeholder="Field" /></SelectTrigger>
          <SelectContent>
            {fields.map((candidate) => (
              <SelectItem key={candidate.key} value={candidate.key}>{candidate.label}</SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>
      <div className="space-y-1">
        <Label className="text-2xs text-muted-foreground">Condition</Label>
        <Select
          value={filter.operator}
          onValueChange={(value) => onChange({ ...filter, operator: value })}
        >
          <SelectTrigger className="h-8 w-36 bg-card"><SelectValue /></SelectTrigger>
          <SelectContent>
            {available.map((operator) => (
              <SelectItem key={operator} value={operator}>
                <OperatorLabel operator={operator} />
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>
      {needsValue(filter.operator) && (
        <div className="space-y-1">
          <Label className="text-2xs text-muted-foreground">
            {filter.operator === "IN" ? "Values (comma separated)" : "Value"}
          </Label>
          <Input
            value={filter.value}
            onChange={(event) => onChange({ ...filter, value: event.target.value })}
            className="h-8 w-48 bg-card"
            placeholder={filter.operator === "IN" ? "Pune, Mumbai" : "Value"}
          />
        </div>
      )}
      {filter.operator === "BETWEEN" && (
        <div className="space-y-1">
          <Label className="text-2xs text-muted-foreground">To</Label>
          <Input
            value={filter.valueTo ?? ""}
            onChange={(event) => onChange({ ...filter, valueTo: event.target.value })}
            className="h-8 w-36 bg-card"
            placeholder="Upper bound"
          />
        </div>
      )}
      <Button type="button" variant="ghost" size="sm" className="h-8 text-muted-foreground" onClick={onRemove}>
        Remove
      </Button>
    </div>
  );
}

export function ReportBuilder({ onSaved }: { onSaved?: () => void }) {
  const metadataQ = useQuery({ queryKey: ["report-builder-metadata"], queryFn: fetchBuilderMetadata });
  const metadata = metadataQ.data;

  const [definition, setDefinition] = useState<CustomReportRequest | null>(null);
  const [view, setView] = useState<View>("detail");
  const [result, setResult] = useState<CustomReportResult | null>(null);
  const [saveOpen, setSaveOpen] = useState(false);
  const [saveName, setSaveName] = useState("");
  const [saveDescription, setSaveDescription] = useState("");
  const [saveRoles, setSaveRoles] = useState<string[]>([]);
  const [savePinned, setSavePinned] = useState(false);

  const active = definition ?? (metadata?.entities[0] ? emptyRequest(metadata.entities[0].key) : null);
  const entity = metadata?.entities.find((candidate) => candidate.key === active?.entity);
  const groupableFields = entity?.fields.filter((field) => field.groupable) ?? [];
  const aggregateFields = entity?.fields.filter((field) => field.aggregates.length > 0) ?? [];

  const patch = (next: Partial<CustomReportRequest>) => {
    if (!active) return;
    setDefinition({ ...active, ...next });
    setResult(null);
  };

  const request: CustomReportRequest | null = useMemo(() => {
    if (!active) return null;
    if (view === "grouped") {
      return {
        ...active,
        columns: [],
        groupBy: active.groupBy,
        aggregate: active.aggregate ?? "COUNT",
        aggregateField: active.aggregate === "COUNT" || !active.aggregate ? null : active.aggregateField,
      };
    }
    return { ...active, groupBy: null, aggregate: null, aggregateField: null };
  }, [active, view]);

  const groupedReady = view !== "grouped" || Boolean(active?.groupBy);
  const runMutation = useMutation({
    mutationFn: () => runCustomReport(request!),
    onSuccess: (data) => setResult(data),
  });
  const exportMutation = useMutation({
    mutationFn: () => exportCustomReport(request!),
    onSuccess: () => toast.success("Export downloaded."),
    onError: (error: Error) => toast.error(error.message),
  });
  const saveMutation = useMutation({
    mutationFn: () =>
      createSavedReport({
        name: saveName.trim(),
        description: saveDescription.trim() || null,
        sharedRoles: saveRoles,
        pinned: savePinned,
        definition: request,
      }),
    onSuccess: () => {
      toast.success("Report saved.");
      setSaveOpen(false);
      setSaveName("");
      setSaveDescription("");
      setSaveRoles([]);
      setSavePinned(false);
      onSaved?.();
    },
    onError: (error: Error) => toast.error(error.message),
  });

  const applyExample = () => {
    const employee = metadata?.entities.find((candidate) => candidate.key === "EMPLOYEE");
    if (!employee) return;
    setDefinition({
      ...emptyRequest(employee.key),
      columns: ["name", "designation", "department", "location", "joiningDate"]
        .filter((key) => employee.fields.some((field) => field.key === key)),
      filters: [
        { field: "employmentStatus", operator: "EQ", value: "PROBATION", valueTo: null },
        { field: "designation", operator: "CONTAINS", value: "Engineer", valueTo: null },
        { field: "location", operator: "CONTAINS", value: "Pune", valueTo: null },
      ],
    });
    setView("detail");
    setResult(null);
  };

  const resultColumns: Column<CustomReportRow>[] = useMemo(() => {
    if (!result) return [];
    return result.columns.map((column) => ({
      key: column.key,
      header: column.label,
      render: (row) => {
        const value = row[column.key];
        if (row.suppressed === true && column.key !== "group") {
          return <span className="text-muted-foreground">Hidden</span>;
        }
        if (value === null || value === undefined) {
          return <span className="text-muted-foreground">—</span>;
        }
        return <span>{String(value)}</span>;
      },
    }));
  }, [result]);

  if (metadataQ.error) {
    return <InlineErrorMessage message={metadataQ.error.message} error={metadataQ.error} onRetry={() => void metadataQ.refetch()} />;
  }
  if (!metadata || !active || !entity) {
    return <EmptyState title="Loading builder" description="Fetching the fields you can report on." />;
  }

  return (
    <div className="space-y-4">
      <Card>
        <CardHeader className="pb-2">
          <CardTitle className="flex items-center gap-2 text-sm">
            <SlidersHorizontal className="h-4 w-4" aria-hidden="true" /> 1. What do you want to report on?
          </CardTitle>
        </CardHeader>
        <CardContent className="flex flex-wrap items-end gap-3">
          <div className="space-y-1.5">
            <Label htmlFor="builder-entity" className="text-xs text-muted-foreground">Entity</Label>
            <Select
              value={active.entity}
              onValueChange={(value) => {
                setDefinition(emptyRequest(value));
                setResult(null);
              }}
            >
              <SelectTrigger id="builder-entity" className="h-9 w-56 bg-card"><SelectValue /></SelectTrigger>
              <SelectContent>
                {metadata.entities.map((candidate) => (
                  <SelectItem key={candidate.key} value={candidate.key}>{candidate.label}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <p className="max-w-md pb-1 text-xs text-muted-foreground">{entity.description}</p>
          <Button type="button" variant="outline" size="sm" onClick={applyExample}>
            <Sparkles className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" />
            Example: engineers on probation in Pune
          </Button>
        </CardContent>
      </Card>

      <Card>
        <CardHeader className="pb-2">
          <CardTitle className="text-sm">2. Shape</CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <Segmented
            value={view}
            onChange={(value) => setView(value as View)}
            options={[
              { value: "detail", label: "Detail rows" },
              { value: "grouped", label: "Grouped summary" },
            ]}
            aria-label="Report shape"
          />

          {view === "detail" ? (
            <fieldset className="space-y-2">
              <legend className="text-xs text-muted-foreground">Columns</legend>
              <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
                {entity.fields.map((field) => (
                  <label key={field.key} className="flex items-center gap-2 rounded-md border px-2.5 py-2 text-sm">
                    <Checkbox
                      checked={active.columns.includes(field.key)}
                      onCheckedChange={(checked) =>
                        patch({
                          columns: checked
                            ? [...active.columns, field.key]
                            : active.columns.filter((key) => key !== field.key),
                        })
                      }
                    />
                    <span className="min-w-0 truncate">{field.label}</span>
                  </label>
                ))}
              </div>
            </fieldset>
          ) : (
            <div className="flex flex-wrap items-end gap-3">
              <div className="space-y-1.5">
                <Label className="text-xs text-muted-foreground">Group by</Label>
                <Select
                  value={active.groupBy ?? NO_GROUP}
                  onValueChange={(value) => patch({ groupBy: value === NO_GROUP ? null : value })}
                >
                  <SelectTrigger className="h-9 w-52 bg-card"><SelectValue placeholder="Group by" /></SelectTrigger>
                  <SelectContent>
                    <SelectItem value={NO_GROUP}>Nothing yet</SelectItem>
                    {groupableFields.map((field) => (
                      <SelectItem key={field.key} value={field.key}>{field.label}</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              <div className="space-y-1.5">
                <Label className="text-xs text-muted-foreground">Aggregate</Label>
                <Select
                  value={active.aggregate ?? "COUNT"}
                  onValueChange={(value) => patch({ aggregate: value, aggregateField: value === "COUNT" ? null : (active.aggregateField ?? aggregateFields[0]?.key ?? null) })}
                >
                  <SelectTrigger className="h-9 w-44 bg-card"><SelectValue /></SelectTrigger>
                  <SelectContent>
                    <SelectItem value="COUNT">Count of records</SelectItem>
                    {metadata.aggregates.filter((aggregate) => aggregate !== "COUNT").map((aggregate) => (
                      <SelectItem key={aggregate} value={aggregate}>{aggregate.replace(/_/g, " ")}</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              {(active.aggregate ?? "COUNT") !== "COUNT" && (
                <div className="space-y-1.5">
                  <Label className="text-xs text-muted-foreground">Of</Label>
                  <Select
                    value={active.aggregateField ?? ""}
                    onValueChange={(value) => patch({ aggregateField: value })}
                  >
                    <SelectTrigger className="h-9 w-48 bg-card"><SelectValue placeholder="Field" /></SelectTrigger>
                    <SelectContent>
                      {aggregateFields
                        .filter((field) => field.aggregates.includes(active.aggregate ?? "COUNT"))
                        .map((field) => (
                          <SelectItem key={field.key} value={field.key}>{field.label}</SelectItem>
                        ))}
                    </SelectContent>
                  </Select>
                </div>
              )}
            </div>
          )}
        </CardContent>
      </Card>

      <Card>
        <CardHeader className="pb-2">
          <CardTitle className="text-sm">3. Filters</CardTitle>
        </CardHeader>
        <CardContent className="space-y-2">
          {active.filters.map((filter, index) => (
            <FilterRow
              key={index}
              filter={filter}
              entity={entity}
              operators={metadata.operators}
              onChange={(next) =>
                patch({ filters: active.filters.map((candidate, i) => (i === index ? next : candidate)) })
              }
              onRemove={() => patch({ filters: active.filters.filter((_, i) => i !== index) })}
            />
          ))}
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => patch({
              filters: [...active.filters, {
                field: entity.fields.find((field) => field.filterable)?.key ?? "",
                operator: "EQ",
                value: "",
                valueTo: null,
              }],
            })}
          >
            Add filter
          </Button>
        </CardContent>
      </Card>

      <div className="flex flex-wrap items-center gap-2">
        <MutButton
          type="button"
          size="sm"
          loading={runMutation.isPending}
          disabled={!groupedReady}
          onClick={() => runMutation.mutate()}
        >
          <Play className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Run report
        </MutButton>
        <MutButton
          type="button"
          size="sm"
          variant="outline"
          loading={exportMutation.isPending}
          disabled={!canExportResult(result)}
          title={exportBlockedReason(result) ?? "Download the complete result as CSV (audited)."}
          onClick={() => exportMutation.mutate()}
        >
          Export CSV
        </MutButton>
        <Button type="button" size="sm" variant="outline" disabled={!groupedReady} onClick={() => setSaveOpen(true)}>
          <Save className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Save report
        </Button>
        {!groupedReady && <p className="text-xs text-muted-foreground">Pick a field to group by first.</p>}
      </div>

      {runMutation.error && (
        <InlineErrorMessage message={runMutation.error.message} error={runMutation.error} onRetry={() => runMutation.mutate()} />
      )}

      {result && (
        <section className="space-y-3" aria-label="Report result">
          {result.privacyNotice && (
            <p className="rounded-md border border-warning/40 bg-warning/10 px-3 py-2 text-xs">
              {result.privacyNotice}
            </p>
          )}
          {result.truncated && (
            <p className="rounded-md border border-warning/40 bg-warning/10 px-3 py-2 text-xs">
              Showing the first {metadata.maxRows} rows. Narrow the filters to see (and export) everything.
            </p>
          )}
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-semibold">
              Result · {result.totalRows} row{result.totalRows === 1 ? "" : "s"}
            </h2>
          </div>
          <DataTable
            columns={resultColumns}
            rows={result.rows}
            rowKey={(_, index) => String(index)}
            emptyTitle="No rows match"
            emptyDescription="Loosen a filter or pick another entity."
            compact
          />
        </section>
      )}

      <Dialog open={saveOpen} onOpenChange={setSaveOpen}>
        <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Save this report</DialogTitle>
            <DialogDescription>
              Saved reports keep this definition and can be re-run or exported later. Sharing is by role.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-3">
            <div className="space-y-1.5">
              <Label htmlFor="saved-name">Name</Label>
              <Input
                id="saved-name"
                value={saveName}
                onChange={(event) => setSaveName(event.target.value)}
                placeholder="Engineers on probation in Pune"
                maxLength={160}
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="saved-description">Description (optional)</Label>
              <Input
                id="saved-description"
                value={saveDescription}
                onChange={(event) => setSaveDescription(event.target.value)}
                placeholder="What this report answers"
                maxLength={500}
              />
            </div>
            <fieldset className="space-y-2">
              <legend className="text-xs text-muted-foreground">Share with roles</legend>
              <div className="grid gap-2 sm:grid-cols-2">
                {metadata.shareableRoles.map((role) => (
                  <label key={role} className="flex items-center gap-2 rounded-md border px-2.5 py-1.5 text-sm">
                    <Checkbox
                      checked={saveRoles.includes(role)}
                      onCheckedChange={(checked) =>
                        setSaveRoles(checked
                          ? [...saveRoles, role]
                          : saveRoles.filter((candidate) => candidate !== role))
                      }
                    />
                    {shareRoleLabel(role)}
                  </label>
                ))}
              </div>
              <p className="text-2xs text-muted-foreground">Leave empty to keep it private to you.</p>
            </fieldset>
            <label htmlFor="saved-pinned" className="flex items-center gap-2 text-sm">
              <Checkbox
                id="saved-pinned"
                checked={savePinned}
                onCheckedChange={(checked) => setSavePinned(checked === true)}
              />
              Pin to the top of Saved reports
            </label>
            {saveMutation.error && <p role="alert" className="text-xs text-danger">{saveMutation.error.message}</p>}
          </div>
          <DialogFooter>
            <Button type="button" variant="outline" size="sm" onClick={() => setSaveOpen(false)}>Cancel</Button>
            <MutButton
              type="button"
              size="sm"
              loading={saveMutation.isPending}
              disabled={!saveName.trim()}
              onClick={() => saveMutation.mutate()}
            >
              Save report
            </MutButton>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
}
