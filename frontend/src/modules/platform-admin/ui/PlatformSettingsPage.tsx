"use client";

// Platform settings — branding, email delivery, notifications, tenant module
// feature flags and maintenance mode. Each tab saves its own slice.
import { useCallback, useState } from "react";
import { Settings } from "lucide-react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPlatformRank } from "@/shared/permissions/platform-roles";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { Skeleton } from "@/components/ui/skeleton";
import { MfaCard } from "@/modules/auth/ui/MfaCard";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import type { PlatformSettingsShape } from "./PlatformSettingsGeneralSections";
import { BrandingSettingsSection, NotificationsSettingsSection } from "./PlatformSettingsGeneralSections";
import { MailDeliveryCard } from "./MailDeliveryCard";
import {
  MaintenanceSettingsSection,
  ModulesSettingsSection,
  RetentionSettingsSection,
} from "./PlatformSettingsAdvancedSections";

export default function PlatformSettingsPage() {
  const queryClient = useQueryClient();
  const session = usePlatformSession();
  const canEdit = hasPlatformRank(session?.user.role, "SUPER_ADMIN");
  // Local draft layered over server settings — null until the first edit,
  // so background refetches never clobber the form mid-edit.
  const [draft, setDraft] = useState<PlatformSettingsShape | null>(null);

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ["platform", "settings"],
    queryFn: () => api.get<{ settings: PlatformSettingsShape }>("/api/v1/platform/settings"),
  });

  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const settings = draft ?? data?.settings ?? null;

  const saveMutation = useMutation({
    mutationFn: ({ settings }: { tab: string; settings: Record<string, unknown> }) =>
      api.patch<{ settings: PlatformSettingsShape }>("/api/v1/platform/settings", { settings }),
    onSuccess: (res) => {
      queryClient.setQueryData(["platform", "settings"], res);
      setDraft(null);
      toast.success("Settings saved.");
      queryClient.invalidateQueries({ queryKey: ["platform", "settings"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  if (error) {
    return (
      <>
        <PageHeader icon={Settings} animate title="Platform settings" />
        <InlineErrorMessage message={(error as Error).message} error={error} onRetry={handleRetry} />
      </>
    );
  }

  if (isLoading || !settings) {
    return (
      <>
        <PageHeader icon={Settings} title="Platform settings" description="Global configuration for the WorkZen HR platform." />
        <div className="space-y-4">
          <Skeleton className="h-9 w-72" />
          <Skeleton className="h-64 w-full" />
        </div>
      </>
    );
  }

  const update = (patch: Partial<PlatformSettingsShape>) => {
    setDraft((d) => ({ ...(d ?? settings), ...patch }));
  };

  const pendingTab = saveMutation.isPending ? saveMutation.variables?.tab : undefined;
  const onSave = (tab: string, savedSettings: Record<string, unknown>) =>
    saveMutation.mutateAsync({ tab, settings: savedSettings });
  const sectionProps = { settings, update, pendingTab, onSave, canEdit };

  return (
    <>
      <PageHeader
        icon={Settings}
        title="Platform settings"
        description="Global configuration for the WorkZen HR platform. Changes apply to every workspace."
      />

      {!canEdit && (
        <p className="rounded-md border bg-muted/40 px-3 py-2 text-xs text-muted-foreground">
          Read-only view — only Super Admins can modify platform settings.
        </p>
      )}

      <Tabs defaultValue="branding">
        <TabsList aria-label="Platform settings sections">
          <TabsTrigger value="branding">Branding & general</TabsTrigger>
          <TabsTrigger value="email">Email</TabsTrigger>
          <TabsTrigger value="notifications">Notifications</TabsTrigger>
          <TabsTrigger value="modules">Modules</TabsTrigger>
          <TabsTrigger value="retention">Data retention</TabsTrigger>
          <TabsTrigger value="maintenance">Maintenance</TabsTrigger>
        </TabsList>

        {/* ---------- Branding & general ---------- */}
        <BrandingSettingsSection {...sectionProps} />

        {/* ---------- Email ---------- */}
        <TabsContent value="email" className="mt-4">
          <MailDeliveryCard />
        </TabsContent>

        {/* ---------- Notifications ---------- */}
        <NotificationsSettingsSection {...sectionProps} />

        {/* ---------- Modules ---------- */}
        <ModulesSettingsSection {...sectionProps} />

        {/* ---------- Data retention ---------- */}
        <RetentionSettingsSection {...sectionProps} />

        {/* ---------- Maintenance ---------- */}
        <MaintenanceSettingsSection {...sectionProps} />
      </Tabs>

      {/* Per-operator security (V40): platform accounts were password-only. */}
      <section className="max-w-xl space-y-3">
        <h2 className="text-sm font-semibold">Your account security</h2>
        <MfaCard />
      </section>
    </>
  );
}
