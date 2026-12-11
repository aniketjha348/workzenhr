"use client";

// Professional-tax state preset picker for the payroll rule editor. Fills the
// editable PT slab rows from the maintained statutory table; the admin can
// still tweak them before saving a new rule version.
import { useState } from "react";
import { MapPin } from "lucide-react";
import { PT_STATE_PRESETS, presetByCode, presetToSlabRows } from "@/modules/payroll/calculators/statutory-presets";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

export function PtPresetPicker({
  onApply,
}: {
  onApply: (
    rows: { upTo: string; value: string }[],
    extra: { februaryAmount?: number; annualCap?: number }
  ) => void;
}) {
  const [code, setCode] = useState("");
  const preset = presetByCode(code);

  return (
    <div className="rounded-md border bg-muted/30 p-3">
      <div className="flex flex-wrap items-end gap-2">
        <div className="min-w-48 flex-1 space-y-1.5">
          <Label htmlFor="pt-state">State preset</Label>
          <Select value={code} onValueChange={setCode}>
            <SelectTrigger id="pt-state">
              <SelectValue placeholder="Choose the work-location state" />
            </SelectTrigger>
            <SelectContent>
              {PT_STATE_PRESETS.map((p) => (
                <SelectItem key={p.code} value={p.code}>
                  {p.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <Button
          type="button"
          variant="outline"
          disabled={!preset}
          onClick={() =>
            preset &&
            onApply(presetToSlabRows(preset), { februaryAmount: preset.februaryAmount, annualCap: preset.annualCap })
          }
        >
          <MapPin className="mr-1.5 h-3.5 w-3.5" /> Apply slabs
        </Button>
      </div>
      {preset ? (
        <p className="mt-2 text-xs text-muted-foreground">
          Effective {preset.effectiveFrom}. {preset.note} Verify against the official state notification before the first live run.
        </p>
      ) : (
        <p className="mt-2 text-xs text-muted-foreground">
          Presets ship for states whose published slabs agree; others can be entered manually.
        </p>
      )}
    </div>
  );
}
