"use client";

// ESS — my payslips card.
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { useState } from "react";
import { Eye } from "lucide-react";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { EmptyState } from "@/components/shared/EmptyState";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { PayslipModal } from "@/modules/payroll/ui/PayslipModal";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { inr } from "@/shared/utils/format";
import type { PayslipDTO } from "@/modules/payroll/types";


const periodLabel = (month?: number, year?: number) =>
  month && year ? new Date(year, month - 1, 1).toLocaleDateString("en-IN", { month: "long", year: "numeric" }) : "—";

export function PayslipsCard({ payslips }: { payslips: PayslipDTO[] }) {
  const session = useTenantSession();
  const [viewing, setViewing] = useState<PayslipDTO | null>(null);

  return (
    <Card className="shadow-card">
      <CardHeader className="pb-3">
        <CardTitle as="h3" className="text-sm font-semibold">My payslips</CardTitle>
        <p className="mt-1 text-xs text-muted-foreground">Latest payroll periods</p>
      </CardHeader>
      <CardContent>
        {payslips.length === 0 ? (
          <EmptyState title="No payslips processed for you yet." className="py-6" />
        ) : (
          <ul className="divide-y">
            {payslips.map((p) => (
              <li
                key={p.id}
                className="-mx-2 flex items-center gap-3 rounded-md px-2 py-2.5 transition-colors duration-(--motion-duration-fast) first:pt-1 last:pb-1 hover:bg-muted/40"
              >
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium">{periodLabel(p.periodMonth, p.periodYear)}</p>
                  <p className="text-xs text-muted-foreground">
                    Net <span className="font-medium tabular-nums text-foreground">{inr(p.net)}</span>
                  </p>
                </div>
                <StatusBadge value={p.runStatus ?? undefined} />
                <Button size="sm" variant="outline" aria-label={`View payslip ${periodLabel(p.periodMonth, p.periodYear)}`} onClick={() => setViewing(p)}>
                  <Eye className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> View
                </Button>
              </li>
            ))}
          </ul>
        )}
      </CardContent>
      <PayslipModal payslip={viewing} tenantName={session?.tenant.name ?? "Your organization"} open={Boolean(viewing)} onOpenChange={(o) => !o && setViewing(null)} />
    </Card>
  );
}
