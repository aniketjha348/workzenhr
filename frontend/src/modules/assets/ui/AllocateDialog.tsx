"use client";

// Assets — allocate dialog. Split from `AssetsPage.tsx` (behavior-preserving);
// owns its employee-options query and allocate mutation.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { AssetDTO } from "@/modules/assets/types";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import { ASSETS_URL } from "./asset-constants";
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
  const employees = useQuery({
    queryKey: ["assets", "employees", "options"],
    queryFn: () => api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200&status=ACTIVE"),
    enabled: Boolean(asset),
    staleTime: 5 * 60_000,
  });

  const options = (employees.data?.rows ?? []).filter((e) => e.employmentStatus !== "EXITED");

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
  if (!asset) return null;

  return (
    <Dialog open onOpenChange={(open) => !open && !allocate.isPending && onClose()}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Allocate asset</DialogTitle>
          <DialogDescription>
            {asset.name}
            {asset.serialNumber ? ` (S/N ${asset.serialNumber})` : ""} is available. The allocation date is recorded automatically.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="allocate-employee">Employee</Label>
            {employees.isError ? (
              <div className="space-y-1.5" role="alert">
                <p className="text-sm text-danger">The employee list could not be loaded — your role may not have directory access.</p>
                <Button variant="outline" size="sm" onClick={() => employees.refetch()}>Try again</Button>
              </div>
            ) : (
              <Select value={employeeId} onValueChange={setEmployeeId}>
                <SelectTrigger id="allocate-employee" className="w-full">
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
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <MutButton loading={allocate.isPending} disabled={!employeeId} onClick={() => allocate.mutate({ id: asset.id, employeeId, note })}>
            Allocate
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
