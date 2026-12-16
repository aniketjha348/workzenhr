"use client";

// Assets — record-return dialog. Split from `AssetsPage.tsx`
// (behavior-preserving); owns its return mutation.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { AssetDTO } from "@/modules/assets/types";
import { ASSETS_URL, RETURN_CONDITIONS } from "./asset-constants";
import { fmtDate, statusLabel } from "@/shared/utils/format";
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
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";

export function ReturnDialog({
  asset,
  onClose,
}: {
  asset: AssetDTO | null;
  onClose: () => void;
}) {
  const [condition, setCondition] = useState<string>("GOOD");
  const [note, setNote] = useState("");

  const seedKey = asset?.id ?? null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setCondition("GOOD");
      setNote("");
    }
  }

  const qc = useQueryClient();

  function invalidateAssets() {
    void qc.invalidateQueries({ queryKey: ["assets"] });
  }

  const returnAsset = useMutation({
    mutationFn: ({ id, condition, note }: { id: string; condition: string; note: string }) =>
      api.post(`${ASSETS_URL}/${id}/return`, { condition, note: note.trim() || undefined }),
    onSuccess: (_d, vars) => {
      toast.success(
        vars.condition === "GOOD"
          ? "Return recorded — the asset is available again."
          : "Return recorded — the asset has been retired."
      );
      onClose();
      invalidateAssets();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  if (!asset) return null;

  return (
    <Dialog open onOpenChange={(open) => !open && !returnAsset.isPending && onClose()}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Record return</DialogTitle>
          <DialogDescription>
            {asset.assignedToName ?? "The current holder"} returns {asset.name}
            {asset.serialNumber ? ` (S/N ${asset.serialNumber})` : ""}
            {asset.assignedAt ? `, held since ${fmtDate(asset.assignedAt)}` : ""}.
          </DialogDescription>
        </DialogHeader>
        <form
          className="space-y-4"
          onSubmit={(e) => {
            e.preventDefault();
            if (!returnAsset.isPending) returnAsset.mutate({ id: asset.id, condition, note });
          }}
        >
          <div className="space-y-1.5">
            <Label htmlFor="return-condition">Condition</Label>
            <Select value={condition} onValueChange={setCondition}>
              <SelectTrigger id="return-condition" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {RETURN_CONDITIONS.map((c) => (
                  <SelectItem key={c} value={c}>
                    {statusLabel(c)}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            <p className="text-xs text-muted-foreground">
              {condition === "GOOD"
                ? "A good return puts the asset back in the available pool."
                : "Damaged or lost returns retire the asset from circulation."}
            </p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="return-note">Note (optional)</Label>
            <Textarea
              id="return-note"
              rows={2}
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder="e.g. Minor scuffs on the lid"
            />
          </div>
          <DialogFooter>
            <Button type="button" variant="outline" onClick={onClose}>
              Cancel
            </Button>
            <MutButton type="submit" loading={returnAsset.isPending}>
              Record return
            </MutButton>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
