"use client";

// Assets — allocate dialog. Split from `AssetsPage.tsx` (behavior-preserving);
// owns its employee-options query and allocate mutation.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { AssetDTO } from "@/modules/assets/types";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import { ASSETS_URL } from "./asset-constants";
import { FormDialog } from "@/components/shared/FormDialog";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";

export function AllocateDialog({
  asset,
  onClose,
}: {
  asset: AssetDTO | null;
  onClose: () => void;
}) {
  const [employeeId, setEmployeeId] = useState("");
  const [note, setNote] = useState("");

  // Directory options for the allocation (exited employees are excluded —
  // the server rejects them with a 409).
  const employees = useEmployeeOptions({ status: "ACTIVE", enabled: Boolean(asset) });

  const options = (employees.data ?? []).filter((e) => e.employmentStatus !== "EXITED");

  const qc = useQueryClient();

  function invalidateAssets() {
    void qc.invalidateQueries({ queryKey: ["assets"] });
  }

  const allocate = useMutation({
    mutationFn: ({ id, employeeId, note }: { id: string; employeeId: string; note: string }) =>
      api.post(`${ASSETS_URL}/${id}/allocate`, { employeeId, note: note.trim() || undefined }),
    onSuccess: () => {
      toast.success("Asset allocated.");
      onClose();
      invalidateAssets();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const seedKey = asset?.id ?? null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setEmployeeId("");
      setNote("");
    }
  }
  const dirty = employeeId !== "" || note !== "";
  if (!asset) return null;

  return (
    <FormDialog
      open
      onOpenChange={(o) => { if (!o) onClose(); }}
      title="Allocate asset"
      description={`${asset.name}${asset.serialNumber ? ` (S/N ${asset.serialNumber})` : ""} is available. The allocation date is recorded automatically.`}
      maxWidth="md"
      dirty={dirty}
      submitting={allocate.isPending}
      footer={null}
      onSubmit={() => {
        if (employeeId && !allocate.isPending) allocate.mutate({ id: asset.id, employeeId, note });
      }}
    >
          <div className="space-y-1.5">
            <Label htmlFor="allocate-employee">Employee <span aria-hidden="true" className="text-destructive">*</span></Label>
            {employees.isError ? (
              <div className="space-y-1.5" role="alert">
                <p className="text-sm text-danger">The employee list could not be loaded — your role may not have directory access.</p>
                <Button type="button" variant="outline" size="sm" onClick={() => employees.refetch()}>Try again</Button>
              </div>
            ) : (
              <Select value={employeeId} onValueChange={setEmployeeId}>
                <SelectTrigger id="allocate-employee" className="w-full" aria-required="true">
                  <SelectValue placeholder={employees.isLoading ? "Loading employees…" : "Pick an employee"} />
                </SelectTrigger>
                <SelectContent>
                  {options.length === 0 && !employees.isLoading && (
                    <div className="px-3 py-2 text-sm text-muted-foreground">No active employees found.</div>
                  )}
                  {options.map((e) => (
                    <SelectItem key={e.id} value={e.id}>
                      {e.name} · {e.employeeCode}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )}
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="allocate-note">Note (optional)</Label>
            <Textarea
              id="allocate-note"
              rows={2}
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder="e.g. Handed over with charger and bag"
            />
          </div>
          <FormDialog.Footer>
            <FormDialog.Cancel />
            <FormDialog.Submit disabled={!employeeId}>Allocate</FormDialog.Submit>
          </FormDialog.Footer>
    </FormDialog>
  );
}
