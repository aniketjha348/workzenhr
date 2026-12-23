"use client";

// Platform plan catalog — pricing cards with inline activate/deactivate and a
// create/edit dialog (basic info, pricing, limits, modules, marketing copy).
import { useCallback, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Check, CreditCard, Plus, Star } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { inr } from "@/shared/utils/format";
import { hasPlatformRank } from "@/shared/permissions/platform-roles";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import type { PlanDTO } from "@/modules/billing/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { PlanEditorDialog } from "./PlanEditorDialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardFooter, CardHeader } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";

export default function PlansPage() {
  const queryClient = useQueryClient();
  const canEdit = hasPlatformRank(usePlatformSession()?.user.role, "SUPER_ADMIN");
  const [editing, setEditing] = useState<PlanDTO | "new" | null>(null);

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ["platform", "plans"],
    queryFn: () => api.get<{ rows: PlanDTO[] }>("/api/v1/platform/plans"),
  });

  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const invalidate = () => queryClient.invalidateQueries({ queryKey: ["platform", "plans"] });

  const toggleMutation = useMutation({
    mutationFn: ({ id, isActive }: { id: string; isActive: boolean }) =>
      api.patch<{ plan: PlanDTO }>(`/api/v1/platform/plans/${id}`, { isActive }),
    onSuccess: (_res, vars) => {
      toast.success(vars.isActive ? "Plan activated — available for new subscriptions." : "Plan deactivated — hidden from new subscriptions.");
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const plans = data?.rows ?? [];

  return (
    <>
      <PageHeader icon={CreditCard} animate
        title="Plans"
        description="Pricing tiers offered to organizations during signup and provisioning."
        actions={
          canEdit ? (
            <Button onClick={() => setEditing("new")}>
              <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> New plan
            </Button>
          ) : undefined
        }
      />

      {error ? (
        <InlineErrorMessage message={(error as Error).message} error={error} onRetry={handleRetry} />
      ) : isLoading ? (
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 3 }).map((_, i) => (
            <Card key={i} className="p-0 shadow-xs">
              <CardContent className="space-y-3 p-6">
                <Skeleton className="h-5 w-28" />
                <Skeleton className="h-8 w-36" />
                <Skeleton className="h-4 w-full" />
                <Skeleton className="h-24 w-full" />
              </CardContent>
            </Card>
          ))}
        </div>
      ) : plans.length === 0 ? (
        <EmptyState
          title="No plans yet"
          description="Create your first pricing tier to start onboarding organizations."
          action={
            canEdit ? (
              <Button onClick={() => setEditing("new")}>
                <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> New plan
              </Button>
            ) : undefined
          }
        />
      ) : (
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
          {plans.map((plan) => {
            const toggling = toggleMutation.isPending && toggleMutation.variables?.id === plan.id;
            const monthly = (plan.perSeatMonthlyPaise ?? plan.priceMonthly * 100) / 100;
            const yearly = (plan.perSeatYearlyPaise ?? plan.priceYearly * 100) / 100;
            const seats = plan.maxSeats ?? plan.maxEmployees;
            return (
              <Card
                key={plan.id}
                className={`relative flex flex-col shadow-xs ${plan.isPopular && plan.isActive ? "border-primary" : ""} ${
                  plan.isActive ? "" : "opacity-60"
                }`}
              >
                {plan.isPopular && (
                  <Badge className="absolute -top-2.5 left-4 gap-1 bg-primary text-primary-foreground">
                    <Star className="h-3 w-3" aria-hidden="true" /> Most popular
                  </Badge>
                )}
                <CardHeader className="pb-3">
                  <div className="flex items-center justify-between gap-2">
                    <h3 className="font-semibold">{plan.name}</h3>
                    <span className="font-mono text-xs text-muted-foreground">{plan.key}</span>
                  </div>
                  <p className="text-sm text-muted-foreground">{plan.description || "No description."}</p>
                </CardHeader>
                <CardContent className="flex-1 space-y-4">
                  <div>
                    <p className="text-2xl font-semibold tracking-tight tabular-nums">
                      {monthly > 0 ? inr(monthly) : "Free"}
                      {monthly > 0 && <span className="text-sm font-normal text-muted-foreground"> / employee / month</span>}
                    </p>
                    {monthly > 0 && yearly > 0 && (
                      <p className="mt-0.5 text-xs text-muted-foreground">{inr(yearly)} per employee billed yearly</p>
                    )}
                    <p className="mt-1 text-xs text-muted-foreground">Up to {seats.toLocaleString("en-IN")} employees</p>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                      {plan.modulesInitialized ? `${plan.modules?.length ?? 0} modules` : "Modules not configured"}
                    </p>
                  </div>
                  <ul className="space-y-1.5">
                    {plan.features.map((f) => (
                      <li key={f} className="flex items-start gap-2 text-sm">
                        <Check className="mt-0.5 h-4 w-4 shrink-0 text-primary-strong" aria-hidden="true" />
                        <span>{f}</span>
                      </li>
                    ))}
                  </ul>
                </CardContent>
                <CardFooter className="flex items-center justify-between border-t pt-4">
                  <div className="flex items-center gap-2">
                    <Switch
                      checked={plan.isActive}
                      disabled={!canEdit || toggling}
                      onCheckedChange={(checked) => {
                        if (canEdit) toggleMutation.mutate({ id: plan.id, isActive: checked });
                      }}
                      aria-label={plan.isActive ? "Deactivate plan" : "Activate plan"}
                    />
                    <span className="text-xs text-muted-foreground">{plan.isActive ? "Active" : "Activate"}</span>
                  </div>
                  {canEdit && (
                    <Button variant="outline" size="sm" onClick={() => setEditing(plan)}>
                      Edit
                    </Button>
                  )}
                </CardFooter>
              </Card>
            );
          })}
        </div>
      )}

      <PlanEditorDialog
        key={editing === "new" ? "new" : editing?.id ?? "none"}
        plan={editing}
        canEdit={canEdit}
        onClose={() => setEditing(null)}
        onSaved={() => {
          invalidate();
          queryClient.invalidateQueries({ queryKey: ["platform", "tenants"] });
        }}
      />
    </>
  );
}
