"use client";

// Payroll rules - new-version dialog bits. Split from PayrollRules.tsx
// (behavior-preserving): section wrapper, numeric field and slab editor.
import type { ReactNode } from "react";
import { Plus, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";

export interface SlabValue {
  upTo: string;
  value: string;
}

export function Section({
  title,
  enabled,
  onToggle,
  children,
}: {
  title: string;
  enabled: boolean;
  onToggle: (v: boolean) => void;
  children: ReactNode;
}) {
  return (
    <div className="rounded-lg border bg-card p-4">
      <div className="mb-3 flex items-center justify-between">
        <p className="text-sm font-semibold">{title}</p>
        <label className="flex items-center gap-2 text-xs text-muted-foreground">
          {enabled ? "Enabled" : "Disabled"}
          <Switch checked={enabled} onCheckedChange={onToggle} aria-label={`Toggle ${title}`} />
        </label>
      </div>
      {children}
    </div>
  );
}

export function NumField({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
  return (
    <div className="space-y-1">
      <Label className="text-xs text-muted-foreground">{label}</Label>
      <Input type="number" min={0} step="any" value={value} onChange={(e) => onChange(e.target.value)} className="h-8" />
    </div>
  );
}

export function SlabEditor({
  headers,
  rows,
  onChange,
}: {
  headers: [string, string];
  rows: SlabValue[];
  onChange: (rows: SlabValue[]) => void;
}) {
  return (
    <div className="space-y-2">
      <div className="grid grid-cols-[1fr_1fr_2rem] gap-2 text-xs font-medium text-muted-foreground">
        <span>{headers[0]}</span>
        <span>{headers[1]}</span>
        <span />
      </div>
      {rows.map((row, i) => (
        <div key={i} className="grid grid-cols-[1fr_1fr_2rem] items-center gap-2">
          <Input
            type="number"
            min={0}
            step="any"
            value={row.upTo}
            className="h-8"
            aria-label={headers[0]}
            onChange={(e) => onChange(rows.map((r, j) => (j === i ? { ...r, upTo: e.target.value } : r)))}
          />
          <Input
            type="number"
            min={0}
            step="any"
            value={row.value}
            className="h-8"
            aria-label={headers[1]}
            onChange={(e) => onChange(rows.map((r, j) => (j === i ? { ...r, value: e.target.value } : r)))}
          />
          <Button
            type="button"
            variant="ghost"
            size="icon"
            className="h-8 w-8 text-muted-foreground hover:text-danger"
            aria-label="Remove slab"
            disabled={rows.length <= 1}
            onClick={() => onChange(rows.filter((_, j) => j !== i))}
          >
            <Trash2 className="h-3.5 w-3.5" />
          </Button>
        </div>
      ))}
      <Button type="button" variant="outline" size="sm" className="h-7" onClick={() => onChange([...rows, { upTo: "", value: "" }])}>
        <Plus className="mr-1 h-3 w-3" /> Add slab
      </Button>
    </div>
  );
}
