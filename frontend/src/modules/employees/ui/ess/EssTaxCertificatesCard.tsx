"use client";

// ESS — my tax certificates card (official TRACES documents).
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { useQuery } from "@tanstack/react-query";
import { Download } from "lucide-react";
import { toast } from "sonner";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { ApiClientError, api } from "@/shared/middleware/client-api.client";
import { fmtDate } from "@/shared/utils/format";
import type { TaxCertificateDTO } from "@/modules/payroll/types";
import { certificateForFinancialYear } from "@/modules/payroll/calculators/tax-certificate";
import { normalizeFbpList } from "@/modules/payroll/ui/fbp-helpers";


export function TaxCertificatesCard({ enabled = true }: { enabled?: boolean }) {
  const certsQ = useQuery({
    queryKey: ["ess", "tax-certificates"],
    // Backend returns ApiResponse<List<...>> — unwrapped to a bare array.
    queryFn: async () =>
      normalizeFbpList<TaxCertificateDTO>(
        await api.get<unknown>("/api/v1/tenant/payroll/tax-certificates/mine"),
      ),
    enabled,
  });
  const rows = certsQ.data ?? [];

  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-3">
        <CardTitle className="text-sm font-medium">My tax certificates</CardTitle>
        <p className="mt-1 text-xs text-muted-foreground">
          Official Form 16 / Form 130 issued by your employer from TRACES, published here once authenticated.
        </p>
      </CardHeader>
      <CardContent>
        {certsQ.isLoading ? (
          <Skeleton className="h-16 w-full" />
        ) : certsQ.isError ? (
          <InlineErrorMessage message={certsQ.error instanceof ApiClientError ? certsQ.error.message : "Could not load certificates."} error={certsQ.error} onRetry={() => void certsQ.refetch()} />
        ) : rows.length === 0 ? (
          <EmptyState title="No tax certificate published for you yet." className="py-6" />
        ) : (
          <ul className="divide-y">
            {rows.map((c) => (
              <li key={c.id} className="flex items-center gap-3 py-2.5 first:pt-0 last:pb-0">
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium">
                    {certificateForFinancialYear(c.financialYear)?.formLabel ?? c.formLabel ?? "Form 16"} · FY {c.financialYear}
                    {c.isDuplicate ? " (duplicate)" : ""}
                  </p>
                  <p className="text-xs text-muted-foreground">
                    {c.publishedAt ? `Published ${fmtDate(c.publishedAt)}` : ""}
                  </p>
                </div>
                <Button
                  size="sm"
                  variant="outline"
                  aria-label={`Download ${c.formLabel} FY ${c.financialYear} PDF`}
                  onClick={() =>
                    void api
                      .download(`/api/v1/tenant/payroll/tax-certificates/${c.id}/download`, c.fileName)
                      .catch((e) => toast.error(e instanceof ApiClientError ? e.message : "Download failed."))
                  }
                >
                  <Download className="mr-1.5 h-3.5 w-3.5" /> PDF
                </Button>
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}
