"use client";

// WorkZen HR — Workspace settings: organization profile & branding,
// members + custom roles permission matrix, and the tenant audit log.
import { Activity, useId, useMemo } from "react";
import { Settings } from "lucide-react";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { SegmentedTabPanel, SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { AuditTab } from "./sections/AuditTab";
import { OrganizationTab } from "./sections/OrganizationTab";
import { RolesTab } from "./sections/RolesTab";

type TabKey = "organization" | "roles" | "audit";

export default function SettingsPage() {
  const tabsId = useId();
  const permissions = usePermissions();
  const canManageSettings = hasPerm(permissions, "settings:manage");
  const canManageRoles = hasPerm(permissions, "roles:manage");
  const canReadAudit = hasPerm(permissions, "audit:read");

  const tabs = useMemo(() => {
    const t: { key: TabKey; label: string }[] = [];
    if (canManageSettings) t.push({ key: "organization", label: "Organization" });
    if (canManageRoles) t.push({ key: "roles", label: "Roles & Permissions" });
    if (canReadAudit) t.push({ key: "audit", label: "Audit log" });
    return t;
  }, [canManageSettings, canManageRoles, canReadAudit]);

  // URL Batch 3: ?tab= is stripped to the perm-aware default (first
  // permitted tab — "organization" for full admins, as before). A seeded
  // tab outside the permitted list clamps via effectiveTab below WITHOUT
  // write-back; the param is retained harmlessly.
  const [tabParam, setTabParam] = useUrlString("tab", tabs[0]?.key ?? "organization");

  if (tabs.length === 0) {
    return (
      <>
        <PageHeader icon={Settings} animate title="Settings" description="Workspace configuration." />
        <RestrictedState what="manage this workspace — please contact your administrator" />
      </>
    );
  }

  const effectiveTab = tabs.some((t) => t.key === tabParam) ? (tabParam as TabKey) : tabs[0].key;

  return (
    <>
      <PageHeader icon={Settings} title="Settings" description="Organization profile, access control and activity history." />
      <SegmentedTabs
        tabs={tabs}
        active={effectiveTab}
        onChange={(k) => setTabParam(k)}
        idPrefix={tabsId}
        panelMode="all"
        aria-label="Settings sections"
      />
      {tabs.some((t) => t.key === "organization") && (
        <SegmentedTabPanel idPrefix={tabsId} tabKey="organization" activeKey={effectiveTab} keepMounted>
          <Activity mode={effectiveTab === "organization" ? "visible" : "hidden"}>
            <OrganizationTab />
          </Activity>
        </SegmentedTabPanel>
      )}
      {tabs.some((t) => t.key === "roles") && (
        <SegmentedTabPanel idPrefix={tabsId} tabKey="roles" activeKey={effectiveTab} keepMounted>
          <Activity mode={effectiveTab === "roles" ? "visible" : "hidden"}>
            <RolesTab />
          </Activity>
        </SegmentedTabPanel>
      )}
      {tabs.some((t) => t.key === "audit") && (
        <SegmentedTabPanel idPrefix={tabsId} tabKey="audit" activeKey={effectiveTab} keepMounted>
          <Activity mode={effectiveTab === "audit" ? "visible" : "hidden"}>
            <AuditTab />
          </Activity>
        </SegmentedTabPanel>
      )}
    </>
  );
}
