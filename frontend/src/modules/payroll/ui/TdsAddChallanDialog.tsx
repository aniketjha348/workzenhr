"use client";

// Payroll TDS - add-challan dialog. Split from PayrollTds.tsx
// (behavior-preserving); owns its save mutation like the original nested form.
import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

export function AddChallanDialog({
  open, onOpenChange, financialYear, quarter, onSaved,
}: {
  open: boolean;
  onOpenChange: (v: boolean) => void;
  financialYear: string;
  quarter: number;
  onSaved: () => void;
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        {open && <AddChallanForm financialYear={financialYear} quarter={quarter} onSaved={onSaved} onClose={() => onOpenChange(false)} />}
      </DialogContent>
    </Dialog>
  );
}

function AddChallanForm({
  financialYear, quarter, onSaved, onClose,
}: {
  financialYear: string;
  quarter: number;
  onSaved: () => void;
  onClose: () => void;
}) {
  const [serial, setSerial] = useState("");
  const [bsr, setBsr] = useState("");
  const [depositDate, setDepositDate] = useState("");
  const [tds, setTds] = useState("");
  const [interest, setInterest] = useState("");
  const [fee, setFee] = useState("");
  const [note, setNote] = useState("");

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/payroll/tds-challans", {
        financialYear,
        quarter,
        challanSerial: serial.trim(),
        bsrCode: bsr.trim() || null,
        depositDate,
        tdsAmount: Number(tds) || 0,
        interestAmount: Number(interest) || 0,
        feeAmount: Number(fee) || 0,
        note: note.trim() || null,
      }),
    onSuccess: () => {
      toast.success("TDS challan recorded");
      onSaved();
      onClose();
    },
    onError: (e: Error) => toast.error(e.message),
  });

  return (
    <>
      <DialogHeader>
        <DialogTitle>Record TDS challan</DialogTitle>
        <DialogDescription>{financialYear} · Q{quarter}</DialogDescription>
      </DialogHeader>
      <div className="grid gap-3 sm:grid-cols-2">
        <div className="space-y-1.5">
          <Label htmlFor="ch-serial">Challan serial</Label>
          <Input id="ch-serial" value={serial} onChange={(e) => setSerial(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="ch-bsr">BSR code</Label>
          <Input id="ch-bsr" value={bsr} onChange={(e) => setBsr(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="ch-date">Deposit date</Label>
          <Input id="ch-date" type="date" value={depositDate} onChange={(e) => setDepositDate(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="ch-tds">TDS amount (₹)</Label>
          <Input id="ch-tds" type="number" min={0} value={tds} onChange={(e) => setTds(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="ch-int">Interest (₹)</Label>
          <Input id="ch-int" type="number" min={0} value={interest} onChange={(e) => setInterest(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="ch-fee">Fee (₹)</Label>
          <Input id="ch-fee" type="number" min={0} value={fee} onChange={(e) => setFee(e.target.value)} />
        </div>
        <div className="space-y-1.5 sm:col-span-2">
          <Label htmlFor="ch-note">Note (optional)</Label>
          <Input id="ch-note" value={note} onChange={(e) => setNote(e.target.value)} />
        </div>
      </div>
      <DialogFooter>
        <Button variant="outline" onClick={onClose}>Cancel</Button>
        <Button
          onClick={() => mutation.mutate()}
          disabled={mutation.isPending || !serial.trim() || !depositDate}
        >
          {mutation.isPending ? "Saving…" : "Save challan"}
        </Button>
      </DialogFooter>
    </>
  );
}
