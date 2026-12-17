"use client";

// WorkZen HR - My account (issue #49).
//
// A personal destination separate from My workspace (ESS: your employment
// record) and Workspace Settings (organization configuration):
//   profile       identity + which details HR manages
//   security      MFA, change password, honest session copy
//   preferences   per-user preferences persisted server-side
//   notifications per-kind in-app notification preferences
// Reachable from the account menu; state lives in ?tab= like every other page.

import { PageHeader } from "@/components/shared/PageHeader";
import { SegmentedTabs } from "@/components/shared/SegmentedTabs";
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

type TabKey = (typeof TABS)[number]["key"];

export default function AccountPage() {
  const [tabParam, setTabParam] = useUrlString("tab", "profile");
  const tab: TabKey = TABS.some((t) => t.key === tabParam) ? (tabParam as TabKey) : "profile";

  return (
    <>
      <PageHeader
        title="My account"
        description="Your personal profile, sign-in security and preferences. Workspace configuration lives in Settings."
      />
      <SegmentedTabs tabs={[...TABS]} active={tab} onChange={(key) => setTabParam(key)} />
      <div className="mt-4">
        {tab === "profile" && <AccountProfileSection />}
        {tab === "security" && <AccountSecuritySection />}
        {tab === "preferences" && <AccountPreferencesSection />}
        {tab === "notifications" && <AccountNotificationsSection />}
      </div>
    </>
  );
}
