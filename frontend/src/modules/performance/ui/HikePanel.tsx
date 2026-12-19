"use client";

// Performance (issue #113) — hike recommendations from final ratings, with
// compensation routing: when the signed-in HR user also holds
// payroll:process, the dialog prefills a real salary-structure revision
// (Payroll API); otherwise it stays an explicit routing stub that Payroll
// applies. The performance module never writes compensation on its own.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { TrendingUp } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { HikeRecommendationDTO } from "@/modules/performance/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";

interface SalaryStructureDTO {
  id: string;
  employeeId: string;
  basicMonthly: number;
  hraMonthly: number;
  otherAllowancesMonthly: number;
  variablePayMonthly: number;
  effectiveFrom: string;
  templateId?: string | null;
  ctcMonthly?: number | null;
  divisorWorkingDays?: number | null;
}

export function HikePanel({ cycleId, cycleName, onClose }: {
  cycleId: string;
  cycleName: string;
  onClose: () => void;
}) {
  const hikesQ = useQuery({
    queryKey: ["performance-hikes", cycleId],
    queryFn: () => api.get<HikeRecommendationDTO[]>(
      `/api/v1/tenant/performance/cycles/${cycleId}/hike-recommendations`
    ),
  });
  const [revision, setRevision] = useState<HikeRecommendationDTO | null>(null);

  return (
    <Dialog open onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <TrendingUp className="h-4 w-4" /> Hike recommendations · {cycleName}
          </DialogTitle>
          <DialogDescription>
            Derived from each participant&apos;s final (or calibrated) rating. Compensation is applied in Payroll.
          </DialogDescription>
        </DialogHeader>
        {hikesQ.error ? (
          <InlineErrorMessage message={hikesQ.error.message} error={hikesQ.error} onRetry={() => void hikesQ.refetch()} />
        ) : !hikesQ.data ? (
          <p className="py-4 text-sm text-muted-foreground">Loading…</p>
        ) : hikesQ.data.length === 0 ? (
          <p className="py-4 text-sm text-muted-foreground">No participant has a rating yet.</p>
        ) : (
          <ul className="space-y-1.5">
            {hikesQ.data.map((row) => (
              <li key={row.participantId} className="flex flex-wrap items-center justify-between gap-2 rounded-lg border p-2.5">
                <span className="min-w-0">
                  <span className="block truncate text-sm font-medium">{row.employeeName ?? row.employeeId}</span>
                  <span className="text-xs text-muted-foreground">
                    Rating {row.finalRating?.toFixed(1) ?? "—"} / 5 · {row.bandLabel ?? "No band"}
                  </span>
                </span>
                <span className="flex items-center gap-2">
                  <Badge variant={row.recommendedPct ? "secondary" : "outline"}>
                    {row.recommendedPct ?? 0}% hike
                  </Badge>
                  <Button size="sm" variant="outline" onClick={() => setRevision(row)}>
                    Salary revision
                  </Button>
                </span>
              </li>
            ))}
          </ul>
        )}
        {revision && (
          <SalaryRevisionDialog recommendation={revision} cycleName={cycleName} onClose={() => setRevision(null)} />
        )}
      </DialogContent>
    </Dialog>
  );
}

function SalaryRevisionDialog({ recommendation, cycleName, onClose }: {
  recommendation: HikeRecommendationDTO;
  cycleName: string;
  onClose: () => void;
}) {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const canRead = hasPerm(permissions, "payroll:read_all") || canProcess;
  const pct = recommendation.recommendedPct ?? 0;
  const structuresQ = useQuery({
    queryKey: ["salary-structures", recommendation.employeeId],
    queryFn: () => api.get<SalaryStructureDTO[]>(
      `/api/v1/tenant/payroll/structures?employeeId=${recommendation.employeeId}`
    ),
    enabled: canRead,
  });
  const current = (structuresQ.data ?? [])
    .slice()
    .sort((a, b) => (a.effectiveFrom < b.effectiveFrom ? 1 : -1))[0] ?? null;
  const scale = (value: number | null | undefined) => Math.round(((value ?? 0) * (100 + pct)) / 100);

  const [basic, setBasic] = useState("");
  const [hra, setHra] = useState("");
  const [allowances, setAllowances] = useState("");
  const [variable, setVariable] = useState("");
  const [seededFor, setSeededFor] = useState<string | null>(null);
  const seedKey = structuresQ.data ? (current?.id ?? "none") : null;
  if (seedKey !== null && seedKey !== seededFor) {
    setSeededFor(seedKey);
    if (current) {
      setBasic(String(scale(current.basicMonthly)));
      setHra(String(scale(current.hraMonthly)));
      setAllowances(String(scale(current.otherAllowancesMonthly)));
      setVariable(String(scale(current.variablePayMonthly)));
    }
  }
  const [effectiveFrom, setEffectiveFrom] = useState(new Date().toISOString().slice(0, 10));
  const [note, setNote] = useState(`Hike ${pct}% from ${cycleName} review`);

  const mutation = useMutation({
    mutationFn: () => api.post("/api/v1/tenant/payroll/structures", {
      employeeId: recommendation.employeeId,
      basicMonthly: Number(basic),
      hraMonthly: Number(hra),
      otherAllowancesMonthly: Number(allowances),
      variablePayMonthly: Number(variable),
      effectiveFrom,
      note: note.trim() || undefined,
    }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["salary-structures", recommendation.employeeId] });
      toast.success("Salary revision created in Payroll.");
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const valid = basic !== "" && Number(basic) >= 0 && effectiveFrom !== "";

  return (
    <Dialog open onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Salary revision · {recommendation.employeeName ?? recommendation.employeeId}</DialogTitle>
          <DialogDescription>
            Prefilled from the final rating ({recommendation.finalRating?.toFixed(1) ?? "—"} / 5 → {pct}% hike).
          </DialogDescription>
        </DialogHeader>
        {!canProcess ? (
          <div className="space-y-2 rounded-lg border border-dashed p-4 text-sm">
            <p className="font-medium">Routing stub</p>
            <p className="text-muted-foreground">
              You do not hold <code className="text-xs">payroll:process</code>, so this recommendation is handed to
              Payroll instead of writing compensation here. Payroll should apply a {pct}% revision for this employee.
            </p>
          </div>
        ) : (
          <div className="space-y-3">
            {structuresQ.error ? (
              <InlineErrorMessage message={structuresQ.error.message} error={structuresQ.error} onRetry={() => void structuresQ.refetch()} />
            ) : structuresQ.isLoading ? (
              <p className="rounded-md bg-muted/40 px-3 py-2 text-xs text-muted-foreground">
                Loading current salary structure…
              </p>
            ) : current ? (
              <p className="rounded-md bg-muted/40 px-3 py-2 text-xs text-muted-foreground">
                Current structure from {current.effectiveFrom}: basic {current.basicMonthly}, HRA {current.hraMonthly},
                allowances {current.otherAllowancesMonthly}. Values below are the {pct}% increase.
              </p>
            ) : (
              <p className="rounded-md bg-muted/40 px-3 py-2 text-xs text-muted-foreground">
                No existing salary structure found for this employee — enter the new monthly components.
              </p>
            )}
            <div className="grid gap-3 sm:grid-cols-2">
              {[
                { id: "basic", label: "Basic (monthly)", value: basic, set: setBasic },
                { id: "hra", label: "HRA (monthly)", value: hra, set: setHra },
                { id: "allowances", label: "Other allowances", value: allowances, set: setAllowances },
                { id: "variable", label: "Variable pay", value: variable, set: setVariable },
              ].map((field) => (
                <div key={field.id} className="space-y-1.5">
                  <Label htmlFor={`perf-revision-${field.id}`}>{field.label}</Label>
                  <Input id={`perf-revision-${field.id}`} type="number" min={0} value={field.value}
                    onChange={(e) => field.set(e.target.value)} />
                </div>
              ))}
              <div className="space-y-1.5">
                <Label htmlFor="perf-revision-effective">Effective from</Label>
                <Input id="perf-revision-effective" type="date" value={effectiveFrom}
                  onChange={(e) => setEffectiveFrom(e.target.value)} />
              </div>
              <div className="space-y-1.5 sm:col-span-2">
                <Label htmlFor="perf-revision-note">Note</Label>
                <Textarea id="perf-revision-note" rows={2} value={note} onChange={(e) => setNote(e.target.value)} />
              </div>
            </div>
            <div className="flex justify-end gap-2">
              <Button type="button" variant="ghost" onClick={onClose}>Cancel</Button>
              <Button type="button" disabled={!valid || mutation.isPending} onClick={() => mutation.mutate()}>
                Create salary revision
              </Button>
            </div>
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}
