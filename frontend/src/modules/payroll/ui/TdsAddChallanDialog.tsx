"use client";

// Payroll TDS - add-challan dialog. Split from PayrollTds.tsx
// (behavior-preserving); owns its save mutation like the original nested form.
import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

const EMPTY_CHALLAN = {
  serial: "",
  bsr: "",
  depositDate: "",
  tds: "",
  interest: "",
  fee: "",
  note: "",
};

export function AddChallanDialog({
  open, onOpenChange, financialYear, quarter, onSaved,
}: {
  open: boolean;
  onOpenChange: (v: boolean) => void;
  financialYear: string;
  quarter: number;
  onSaved: () => void;
}) {
  const [serial, setSerial] = useState(EMPTY_CHALLAN.serial);
  const [bsr, setBsr] = useState(EMPTY_CHALLAN.bsr);
  const [depositDate, setDepositDate] = useState(EMPTY_CHALLAN.depositDate);
  const [tds, setTds] = useState(EMPTY_CHALLAN.tds);
  const [interest, setInterest] = useState(EMPTY_CHALLAN.interest);
  const [fee, setFee] = useState(EMPTY_CHALLAN.fee);
  const [note, setNote] = useState(EMPTY_CHALLAN.note);

  // Dirty baseline for the discard guard: the blank form as seeded on open.
  // (The previous inner-form mount-on-open reset is reproduced here.)
  const [baseline, setBaseline] = useState(() => JSON.stringify(EMPTY_CHALLAN));
  const seedKey = open ? "open" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setSerial(EMPTY_CHALLAN.serial);
      setBsr(EMPTY_CHALLAN.bsr);
      setDepositDate(EMPTY_CHALLAN.depositDate);
      setTds(EMPTY_CHALLAN.tds);
      setInterest(EMPTY_CHALLAN.interest);
      setFee(EMPTY_CHALLAN.fee);
      setNote(EMPTY_CHALLAN.note);
      setBaseline(JSON.stringify(EMPTY_CHALLAN));
    }
  }
  const dirty =
    JSON.stringify({ serial, bsr, depositDate, tds, interest, fee, note }) !== baseline;
  const valid = serial.trim() !== "" && depositDate !== "";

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
      onOpenChange(false);
    },
    onError: (e: Error) => toast.error(e.message),
  });

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Record TDS challan"
      description={`${financialYear} · Q${quarter}`}
      maxWidth="lg"
      dirty={dirty}
      submitting={mutation.isPending}
      footer={null}
      onSubmit={() => mutation.mutate()}
    >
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
      <FormDialog.Footer>
        <FormDialog.Cancel />
        <FormDialog.Submit disabled={!valid}>Save challan</FormDialog.Submit>
      </FormDialog.Footer>
    </FormDialog>
  );
}
