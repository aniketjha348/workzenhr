"use client";

// Performance (issue #113) — HR-only calibration surface: rating
// distribution, 9-box matrix, per-row calibration and the forced-
// distribution helper (preview only; HR applies each suggestion).
import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { BarChart3 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type {
  CalibrationRowDTO, CalibrationViewDTO, ForcedDistributionSuggestionDTO,
} from "@/modules/performance/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { DEFAULT_FORCED_DISTRIBUTION } from "./performance-constants";

export function CalibrationPanel({ cycleId, onClose }: { cycleId: string; onClose: () => void }) {
  const qc = useQueryClient();
  const calibrationQ = useQuery({
    queryKey: ["performance-calibration", cycleId],
    queryFn: () => api.get<CalibrationViewDTO>(`/api/v1/tenant/performance/cycles/${cycleId}/calibration`),
  });
  const [bands, setBands] = useState(DEFAULT_FORCED_DISTRIBUTION.map((band) => ({ ...band })));
  const [suggestion, setSuggestion] = useState<ForcedDistributionSuggestionDTO | null>(null);

  const preview = useMutation({
    mutationFn: () => api.post<ForcedDistributionSuggestionDTO>(
      `/api/v1/tenant/performance/cycles/${cycleId}/calibration/preview`,
      { bands: bands.filter((b) => b.percent > 0) }
    ),
    onSuccess: setSuggestion,
    onError: (err: Error) => toast.error(err.message),
  });
  const calibrate = useMutation({
    mutationFn: ({ participantId, rating, potential }: { participantId: string; rating: number; potential?: number }) =>
      api.patch(`/api/v1/tenant/performance/cycles/${cycleId}/stage`, {
        action: "calibrate",
        participantId,
        rating,
        ...(potential ? { potentialRating: potential } : {}),
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-calibration", cycleId] });
      await qc.invalidateQueries({ queryKey: ["performance-cycle", cycleId] });
      toast.success("Calibration saved.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const totalPct = bands.reduce((sum, band) => sum + (Number(band.percent) || 0), 0);
  const view = calibrationQ.data;
  const cells = useMemo(() => view?.nineBox ?? [], [view]);

  return (
    <Dialog open onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-4xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <BarChart3 className="h-4 w-4" /> Calibration · {view?.cycleName ?? "Review cycle"}
          </DialogTitle>
          <DialogDescription>
            HR-only view: rating distribution, the 9-box matrix and a forced-distribution helper.
            Suggested ratings are previews until applied per row.
          </DialogDescription>
        </DialogHeader>

        {calibrationQ.error ? (
          <InlineErrorMessage message={calibrationQ.error.message} error={calibrationQ.error} onRetry={() => void calibrationQ.refetch()} />
        ) : !view ? (
          <p className="py-4 text-sm text-muted-foreground">Loading…</p>
        ) : (
          <div className="space-y-5">
            <section className="space-y-2">
              <h3 className="text-sm font-semibold">Rating distribution</h3>
              <ul className="space-y-1.5">
                {view.distribution.map((bucket) => (
                  <li key={bucket.label} className="flex items-center gap-3 text-xs">
                    <span className="w-16 shrink-0 tabular-nums text-muted-foreground">{bucket.label}</span>
                    <span className="h-3 flex-1 overflow-hidden rounded-full bg-muted">
                      <span className="block h-full rounded-full bg-primary" style={{ width: `${Math.min(100, bucket.pct)}%` }} />
                    </span>
                    <span className="w-16 shrink-0 text-right tabular-nums">{bucket.count} · {bucket.pct}%</span>
                  </li>
                ))}
              </ul>
            </section>

            <section className="space-y-2">
              <h3 className="text-sm font-semibold">9-box matrix</h3>
              <div className="space-y-2" role="grid" aria-label="Nine-box matrix">
                {[3, 2, 1].map((potential) => (
                  <div key={potential} role="row" className="grid grid-cols-3 gap-2">
                    {[1, 2, 3].map((performance) => {
                      const cell = cells.find((c) => c.performanceBox === performance && c.potentialBox === potential);
                      return (
                        <div key={`${performance}-${potential}`} role="gridcell"
                          className="min-h-20 rounded-md border p-2 text-xs">
                          <p className="font-medium">{cell?.label ?? "—"}</p>
                          <p className="text-2xs text-muted-foreground">P{potential} · Perf {performance}</p>
                          {cell && cell.employeeNames.length > 0 ? (
                            <ul className="mt-1 space-y-0.5">
                              {cell.employeeNames.map((name) => <li key={name} className="truncate">{name}</li>)}
                            </ul>
                          ) : (
                            <p className="mt-1 text-2xs text-muted-foreground">Empty</p>
                          )}
                        </div>
                      );
                    })}
                  </div>
                ))}
              </div>
              <p className="text-xs text-muted-foreground">Rows: potential high → low. Columns: performance low → high.</p>
            </section>

            <section className="space-y-2">
              <h3 className="text-sm font-semibold">Calibrate participants</h3>
              <ul className="space-y-2">
                {view.rows.map((row) => (
                  <CalibrationRowEditor key={row.participantId} row={row}
                    onApply={(rating, potential) => calibrate.mutate({ participantId: row.participantId, rating, potential })}
                    pending={calibrate.isPending} />
                ))}
                {view.rows.length === 0 && <li className="text-sm text-muted-foreground">No participants.</li>}
              </ul>
            </section>

            <section className="space-y-2 rounded-lg border p-3">
              <h3 className="text-sm font-semibold">Forced-distribution helper</h3>
              <div className="grid gap-2 sm:grid-cols-5">
                {bands.map((band, index) => (
                  <div key={band.rating} className="space-y-1">
                    <Label htmlFor={`perf-band-${band.rating}`} className="text-xs">Rating {band.rating} %</Label>
                    <Input id={`perf-band-${band.rating}`} type="number" min={0} max={100} value={band.percent}
                      onChange={(e) => setBands((rows) => rows.map((row, i) =>
                        i === index ? { ...row, percent: Number(e.target.value) } : row))} />
                  </div>
                ))}
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <Button type="button" size="sm" variant="outline" disabled={totalPct !== 100 || preview.isPending}
                  onClick={() => preview.mutate()}>
                  Preview normalisation
                </Button>
                <span className={totalPct === 100 ? "text-xs text-muted-foreground" : "text-xs text-danger dark:text-danger"}>
                  {totalPct}% allocated{totalPct === 100 ? "" : " (must be 100%)"}
                </span>
              </div>
              {suggestion && (
                <div className="space-y-1.5">
                  <p className="text-xs text-muted-foreground">{suggestion.note}</p>
                  <ul className="space-y-1">
                    {suggestion.rows.map((row) => (
                      <li key={row.participantId} className="flex items-center justify-between gap-2 rounded-md bg-muted/40 px-2.5 py-1.5 text-sm">
                        <span className="min-w-0 truncate">{row.employeeName ?? row.participantId}</span>
                        <span className="flex items-center gap-2 text-xs">
                          <span className="text-muted-foreground">now {row.currentRating?.toFixed(1) ?? "—"}</span>
                          <Badge variant="outline">→ {row.suggestedRating?.toFixed(1)}</Badge>
                          <Button type="button" size="sm" variant="outline" disabled={row.suggestedRating == null || calibrate.isPending}
                            onClick={() => row.suggestedRating != null && calibrate.mutate({ participantId: row.participantId, rating: row.suggestedRating })}>
                            Apply
                          </Button>
                        </span>
                      </li>
                    ))}
                  </ul>
                </div>
              )}
            </section>
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}

function CalibrationRowEditor({ row, onApply, pending }: {
  row: CalibrationRowDTO;
  onApply: (rating: number, potential?: number) => void;
  pending: boolean;
}) {
  const [rating, setRating] = useState(row.calibratedRating == null ? "" : String(row.calibratedRating));
  const [potential, setPotential] = useState(row.potentialRating == null ? "2" : String(row.potentialRating));
  const ratingValue = Number(rating);
  const valid = rating !== "" && ratingValue >= 1 && ratingValue <= 5;
  return (
    <li className="grid items-end gap-2 rounded-lg border p-2.5 sm:grid-cols-[1fr_130px_90px_auto]">
      <div className="min-w-0">
        <p className="truncate text-sm font-medium">{row.employeeName ?? row.employeeId}</p>
        <p className="text-xs text-muted-foreground">
          Manager {row.managerRating?.toFixed(1) ?? "—"} · final {row.finalRating?.toFixed(1) ?? "—"}
          {row.reviewerName ? ` · reviewer ${row.reviewerName}` : ""}
        </p>
      </div>
      <div className="space-y-1">
        <Label htmlFor={`cal-rating-${row.participantId}`} className="text-xs">Calibrated (1–5)</Label>
        <Input id={`cal-rating-${row.participantId}`} type="number" min={1} max={5} step={0.1}
          value={rating} onChange={(e) => setRating(e.target.value)} />
      </div>
      <div className="space-y-1">
        <Label id={`cal-potential-${row.participantId}`} className="text-xs">Potential</Label>
        <Select value={potential} onValueChange={setPotential}>
          <SelectTrigger aria-labelledby={`cal-potential-${row.participantId}`}><SelectValue /></SelectTrigger>
          <SelectContent>
            <SelectItem value="1">1 · Low</SelectItem>
            <SelectItem value="2">2 · Medium</SelectItem>
            <SelectItem value="3">3 · High</SelectItem>
          </SelectContent>
        </Select>
      </div>
      <Button type="button" size="sm" disabled={!valid || pending} onClick={() => onApply(ratingValue, Number(potential))}>
        Apply
      </Button>
    </li>
  );
}
