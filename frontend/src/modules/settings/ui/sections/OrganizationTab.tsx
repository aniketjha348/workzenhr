"use client";

// Organization tab orchestration — moved verbatim from `SettingsPage.tsx`;
// the per-section JSX now lives in the sibling section components and this
// file owns the settings query, form state, seeding, and save mutation.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { DEFAULT_BRAND_COLORS } from "@/shared/constants/app-constants";
import { usePermissions, useSessionStore, useTenantSession } from "@/modules/auth/services/session-store.client";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/shared/utils/cn";
import { Skeleton as UiSkeleton } from "@/components/ui/skeleton";
import { StatutoryProfileSection } from "../StatutoryProfileSection";
import type { TenantSettingsDTO } from "../../types";
import { BrandingSection } from "./BrandingSection";
import { LeaveYearSection } from "./LeaveYearSection";
import { OrganizationProfileSection } from "./OrganizationProfileSection";
import { TaxDeclarationsSection } from "./TaxDeclarationsSection";
import { WorkingWeekSection } from "./WorkingWeekSection";
import { WorkspaceSidebar } from "./WorkspaceSidebar";
import { sameWeekdaySet } from "./organization-constants";
import type { OrganizationForm, OrganizationWithLock } from "./settings-types";

export function OrganizationTab() {
  const qc = useQueryClient();
  const session = useTenantSession();
  const permissions = usePermissions();
  const settingsQ = useQuery({
    queryKey: ["tenant-settings"],
    queryFn: () => api.get<TenantSettingsDTO>("/api/v1/tenant/settings"),
  });

  const [form, setForm] = useState<OrganizationForm>({
    name: "",
    industry: "",
    companySize: "",
    about: "",
    logoText: "",
    brandColor: "",
    timezone: "Asia/Kolkata",
    leaveYearType: "CALENDAR",
    leaveYearStartMonth: 1,
    allowCrossYearLeave: true,
    taxDeclarationLockDayMonth: "",
  });
  const [seededOrgId, setSeededOrgId] = useState<string | null>(null);
  const [customColor, setCustomColor] = useState("");
  const [weeklyOffDays, setWeeklyOffDays] = useState<number[]>([0]);

  const org = settingsQ.data?.organization as OrganizationWithLock | undefined;
  // Seed the form when a new organization's data first resolves, using the
  // documented adjust-state-during-render pattern keyed by org id — later
  // refetches of the same org never clobber in-progress edits.
  if (org && seededOrgId !== org.id) {
    setSeededOrgId(org.id);
    setForm({
      name: org.name,
      industry: org.industry ?? "",
      companySize: org.companySize ?? "",
      about: org.about ?? "",
      logoText: org.logoText ?? "",
      brandColor: org.brandColor,
      timezone: org.timezone ?? "Asia/Kolkata",
      leaveYearType: org.leaveYearType ?? "CALENDAR",
      leaveYearStartMonth: org.leaveYearStartMonth ?? 1,
      allowCrossYearLeave: org.allowCrossYearLeave ?? true,
      taxDeclarationLockDayMonth: org.taxDeclarationLockDayMonth ?? "",
    });
    setCustomColor(DEFAULT_BRAND_COLORS.includes(org.brandColor as (typeof DEFAULT_BRAND_COLORS)[number]) ? "" : org.brandColor);
    setWeeklyOffDays(org.weeklyOffDays ?? [0]);
  }

  const effectiveColor = customColor.trim() || form.brandColor;

  const mutation = useMutation({
    mutationFn: () =>
      api.patch("/api/v1/tenant/settings", {
        name: form.name.trim(),
        industry: form.industry || null,
        companySize: form.companySize || null,
        about: form.about.trim() || null,
        logoText: form.logoText.trim() || undefined,
        brandColor: effectiveColor,
        weeklyOffDays: [...weeklyOffDays].sort((a, b) => a - b),
        timezone: form.timezone,
        leaveYearType: form.leaveYearType,
        leaveYearStartMonth: form.leaveYearStartMonth,
        allowCrossYearLeave: form.allowCrossYearLeave,
        taxDeclarationLockDayMonth: form.taxDeclarationLockDayMonth.trim() || null,
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["tenant-settings"] });
      await useSessionStore.getState().refresh(); // live-update sidebar branding
      toast.success("Organization profile updated.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const dirty =
    !!org &&
    (form.name !== org.name ||
      form.industry !== (org.industry ?? "") ||
      form.companySize !== (org.companySize ?? "") ||
      form.about !== (org.about ?? "") ||
      form.logoText !== (org.logoText ?? "") ||
      effectiveColor !== org.brandColor ||
      form.timezone !== org.timezone ||
      form.leaveYearType !== org.leaveYearType ||
      form.leaveYearStartMonth !== org.leaveYearStartMonth ||
      form.allowCrossYearLeave !== org.allowCrossYearLeave ||
      form.taxDeclarationLockDayMonth !== (org.taxDeclarationLockDayMonth ?? "") ||
      !sameWeekdaySet(weeklyOffDays, org.weeklyOffDays ?? [0]));
  const colorValid = /^#[0-9a-fA-F]{6}$/.test(effectiveColor);

  const discardChanges = () => {
    if (!org) return;
    setForm({
      name: org.name,
      industry: org.industry ?? "",
      companySize: org.companySize ?? "",
      about: org.about ?? "",
      logoText: org.logoText ?? "",
      brandColor: org.brandColor,
      timezone: org.timezone ?? "Asia/Kolkata",
      leaveYearType: org.leaveYearType ?? "CALENDAR",
      leaveYearStartMonth: org.leaveYearStartMonth ?? 1,
      allowCrossYearLeave: org.allowCrossYearLeave ?? true,
      taxDeclarationLockDayMonth: org.taxDeclarationLockDayMonth ?? "",
    });
    setCustomColor(DEFAULT_BRAND_COLORS.includes(org.brandColor as (typeof DEFAULT_BRAND_COLORS)[number]) ? "" : org.brandColor);
    setWeeklyOffDays(org.weeklyOffDays ?? [0]);
  };

  if (settingsQ.error) return <InlineErrorMessage message={settingsQ.error.message} error={settingsQ.error} onRetry={() => void settingsQ.refetch()} />;
  if (settingsQ.isLoading || !org) {
    return (
      <div className="grid gap-4 lg:grid-cols-3">
        <UiSkeleton className="h-96 w-full rounded-lg lg:col-span-2" />
        <UiSkeleton className="h-64 w-full rounded-lg" />
      </div>
    );
  }

  return (
    <div className="grid gap-4 lg:grid-cols-3">
      <Card className="p-0 shadow-xs lg:col-span-2">
        <CardContent className="space-y-5 p-5">
          <OrganizationProfileSection form={form} setForm={setForm} />

          <BrandingSection
            form={form}
            setForm={setForm}
            customColor={customColor}
            setCustomColor={setCustomColor}
            effectiveColor={effectiveColor}
            orgName={org.name}
          />

          <WorkingWeekSection weeklyOffDays={weeklyOffDays} setWeeklyOffDays={setWeeklyOffDays} />

          <LeaveYearSection form={form} setForm={setForm} />

          <TaxDeclarationsSection form={form} setForm={setForm} />

          {hasPerm(permissions, "settings:manage") && (
            <StatutoryProfileSection
              statutory={settingsQ.data?.statutory ?? null}
              onSaved={() => settingsQ.refetch()}
            />
          )}

          <div
            className={cn(
              "flex flex-wrap items-center justify-end gap-2 border-t pt-4",
              dirty &&
                "sticky bottom-3 z-10 rounded-lg border bg-card/95 px-3.5 py-3 shadow-pop backdrop-blur supports-[backdrop-filter]:bg-card/90",
            )}
          >
            {dirty && (
              <>
                <p role="status" className="mr-auto flex items-center gap-2 text-xs font-medium text-muted-foreground">
                  <span className="h-1.5 w-1.5 shrink-0 rounded-full bg-warning" aria-hidden="true" />
                  You have unsaved changes.
                </p>
                <Button type="button" variant="ghost" size="sm" onClick={discardChanges}>
                  Discard
                </Button>
              </>
            )}
            <MutButton loading={mutation.isPending} disabled={!dirty || !colorValid || form.name.trim().length < 2} onClick={() => mutation.mutate()}>
              Save changes
            </MutButton>
          </div>
        </CardContent>
      </Card>

      <WorkspaceSidebar org={org} session={session} features={settingsQ.data?.features ?? {}} />
    </div>
  );
}
