"use client";

// Assets — add / edit asset dialog. Split from `AssetsPage.tsx`
// (behavior-preserving); owns its save mutation like the employee form dialog.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { AssetDTO } from "@/modules/assets/types";
import { ASSETS_URL, ASSET_CATEGORIES } from "./asset-constants";
import { statusLabel } from "@/shared/utils/format";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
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
import { Textarea } from "@/components/ui/textarea";

interface AssetForm {
  name: string;
  category: string;
  serialNumber: string;
  make: string;
  model: string;
  purchaseDate: string;
  value: string;
  notes: string;
}

const EMPTY_ASSET_FORM: AssetForm = {
  name: "",
  category: "LAPTOP",
  serialNumber: "",
  make: "",
  model: "",
  purchaseDate: "",
  value: "",
  notes: "",
};

export function AssetFormDialog({
  open,
  onOpenChange,
  asset,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  asset: AssetDTO | null;
}) {
  const [form, setForm] = useState<AssetForm>(EMPTY_ASSET_FORM);

  // Re-seed whenever the dialog opens on a (different) asset — guarded
  // render-phase reset (React docs pattern), not an effect.
  const seedKey = open ? (asset?.id ?? "new") : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setForm(
        asset
          ? {
              name: asset.name,
              category: asset.category,
              serialNumber: asset.serialNumber ?? "",
              make: asset.make ?? "",
              model: asset.model ?? "",
              purchaseDate: asset.purchaseDate ?? "",
              value: asset.value != null ? String(asset.value) : "",
              notes: asset.notes ?? "",
            }
          : EMPTY_ASSET_FORM
      );
    }
  }

  const valid = form.name.trim().length > 0;

  const qc = useQueryClient();

  function invalidateAssets() {
    void qc.invalidateQueries({ queryKey: ["assets"] });
  }

  const save = useMutation({
    mutationFn: ({ id, form }: { id: string | null; form: AssetForm }) => {
      const body = {
        name: form.name.trim(),
        category: form.category,
        serialNumber: form.serialNumber.trim(),
        make: form.make.trim(),
        model: form.model.trim(),
        purchaseDate: form.purchaseDate || null,
        value: form.value.trim() === "" ? null : Number(form.value),
        notes: form.notes.trim(),
      };
      return id ? api.patch(`${ASSETS_URL}/${id}`, body) : api.post(ASSETS_URL, body);
    },
    onSuccess: (_d, vars) => {
      toast.success(vars.id ? "Asset updated." : "Asset registered.");
      onOpenChange(false);
      invalidateAssets();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <Dialog open={open} onOpenChange={(o) => !save.isPending && onOpenChange(o)}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{asset ? `Edit ${asset.name}` : "Add asset"}</DialogTitle>
          <DialogDescription>Serial numbers must be unique across the workspace.</DialogDescription>
        </DialogHeader>
        <form
          className="space-y-4"
          onSubmit={(e) => {
            e.preventDefault();
            if (valid && !save.isPending) save.mutate({ id: asset?.id ?? null, form });
          }}
        >
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="asset-name">Name <span aria-hidden="true" className="text-destructive">*</span></Label>
              <Input
                id="asset-name"
                required
                aria-required="true"
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="e.g. MacBook Pro 14 M3"
                aria-describedby="asset-name-hint"
              />
              <p id="asset-name-hint" className="text-xs text-muted-foreground">Name is required</p>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="asset-category">Category</Label>
              <Select value={form.category} onValueChange={(v) => setForm({ ...form, category: v })}>
                <SelectTrigger id="asset-category" className="w-full">
                  <SelectValue placeholder="Pick a category" />
                </SelectTrigger>
                <SelectContent>
                  {ASSET_CATEGORIES.map((c) => (
                    <SelectItem key={c} value={c}>
                      {statusLabel(c)}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="asset-serial">Serial number</Label>
              <Input
                id="asset-serial"
                value={form.serialNumber}
                onChange={(e) => setForm({ ...form, serialNumber: e.target.value })}
                placeholder="e.g. C02XK1YZLVDL"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="asset-purchase-date">Purchase date</Label>
              <Input
                id="asset-purchase-date"
                type="date"
                value={form.purchaseDate}
                onChange={(e) => setForm({ ...form, purchaseDate: e.target.value })}
              />
            </div>
          </div>
          <div className="grid gap-4 sm:grid-cols-3">
            <div className="space-y-1.5">
              <Label htmlFor="asset-make">Make</Label>
              <Input id="asset-make" value={form.make} onChange={(e) => setForm({ ...form, make: e.target.value })} placeholder="Apple" />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="asset-model">Model</Label>
              <Input id="asset-model" value={form.model} onChange={(e) => setForm({ ...form, model: e.target.value })} placeholder="A2918" />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="asset-value">Value</Label>
              <div className="relative">
                <span className="pointer-events-none absolute inset-y-0 left-3 flex items-center text-sm text-muted-foreground" aria-hidden="true">₹</span>
                <Input
                  id="asset-value"
                  type="number"
                  min={0}
                  step="0.01"
                  className="pl-7 tabular-nums"
                  value={form.value}
                  onChange={(e) => setForm({ ...form, value: e.target.value })}
                  placeholder="0"
                />
              </div>
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="asset-notes">Notes</Label>
            <Textarea
              id="asset-notes"
              rows={3}
              value={form.notes}
              onChange={(e) => setForm({ ...form, notes: e.target.value })}
              placeholder="Optional — condition at purchase, accessories included…"
            />
          </div>
          <DialogFooter>
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>
              Cancel
            </Button>
            <MutButton type="submit" loading={save.isPending} disabled={!valid}>
              {asset ? "Save changes" : "Register asset"}
            </MutButton>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
