"use client";

// WorkZen HR - My account (issue #49, mobile Me/Profile hub #62).
//
// A personal destination separate from My workspace (ESS: your employment
// record) and Workspace Settings (organization configuration):
//   profile       identity, editable links, HR-managed employment details
//   security      MFA, change password, honest session copy
//   preferences   per-user preferences persisted server-side
//   notifications per-kind in-app notification preferences
// Reachable from the mobile "Me" bottom-nav destination, the account menu
// and the ESS header avatar; state lives in ?tab= like every other page.

import { useId } from "react";
import { PageHeader } from "@/components/shared/PageHeader";
import { UserRound } from "lucide-react";
import { SegmentedTabPanel, SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { AccountProfileSection } from "./AccountProfileSection";
import { AccountSecuritySection } from "./AccountSecuritySection";
import { AccountPreferencesSection } from "./AccountPreferencesSection";
import { AccountNotificationsSection } from "./AccountNotificationsSection";

const TABS = [
  { key: "profile", label: "Profile" },
  { key: "security", label: "Sign-in & security" },
  { key: "preferences", label: "Preferences" },
  { key: "notifications", label: "Notifications" },
] as const;

export type AccountTabKey = (typeof TABS)[number]["key"];

export default function AccountPage() {
  const tabsId = useId();
  const [tabParam, setTabParam] = useUrlString("tab", "profile");
  const tab: AccountTabKey = TABS.some((t) => t.key === tabParam) ? (tabParam as AccountTabKey) : "profile";

  return (
    <>
      <PageHeader icon={UserRound} animate
        title="My account"
        description="Your personal profile, sign-in security and preferences. Workspace configuration lives in Settings."
      />
      <SegmentedTabs
        tabs={[...TABS]}
        active={tab}
        onChange={(key) => setTabParam(key)}
        idPrefix={tabsId}
        panelMode="active"
        aria-label="My account sections"
      />
      <SegmentedTabPanel idPrefix={tabsId} tabKey={tab} activeKey={tab} className="mt-4">
        {tab === "profile" && <AccountProfileSection onOpenTab={(next) => setTabParam(next)} />}
        {tab === "security" && <AccountSecuritySection />}
        {tab === "preferences" && <AccountPreferencesSection />}
        {tab === "notifications" && <AccountNotificationsSection />}
      </SegmentedTabPanel>
    </>
  );
}
