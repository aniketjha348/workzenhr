"use client";

// Assets — asset detail dialog. Split from `AssetsPage.tsx` (behavior-preserving).
import type { ReactNode } from "react";
import type { AssetDTO } from "@/modules/assets/types";
import { fmtDate, inr, statusLabel } from "@/shared/utils/format";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";

export function AssetDetailDialog({
  asset,
  open,
  onOpenChange,
}: {
  asset: AssetDTO | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{asset?.name ?? "Asset"}</DialogTitle>
          <DialogDescription>
            {statusLabel(asset?.category ?? "")} · {asset?.serialNumber ? `S/N ${asset.serialNumber}` : "no serial number"}
          </DialogDescription>
        </DialogHeader>
        {asset && (
          <dl className="space-y-4">
            <div className="flex items-center gap-3">
              <StatusBadge value={asset.status} />
              {asset.value != null && <span className="text-sm tabular-nums text-muted-foreground">Value {inr(asset.value)}</span>}
            </div>
            <div className="divide-y rounded-lg border text-sm">
              <DetailRow label="Make / model" value={[asset.make, asset.model].filter(Boolean).join(" ") || "—"} />
              <DetailRow label="Serial number" value={asset.serialNumber ?? "—"} />
              <DetailRow label="Purchase date" value={fmtDate(asset.purchaseDate)} />
              <DetailRow label="Currently held by" value={asset.assignedToName ? `${asset.assignedToName}${asset.assignedAt ? ` (since ${fmtDate(asset.assignedAt)})` : ""}` : "Not assigned"} />
              <DetailRow label="Allocations to date" value={String(asset.assignmentCount ?? 0)} />
            </div>
            {asset.notes && <p className="rounded-md bg-muted/40 px-3 py-2 text-sm text-muted-foreground">{asset.notes}</p>}
          </dl>
        )}
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Close
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function DetailRow({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-4 px-3 py-2">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="text-right font-medium">{value}</dd>
    </div>
  );
}
