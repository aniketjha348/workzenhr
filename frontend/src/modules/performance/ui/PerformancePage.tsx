"use client";

// WorkZen HR — Performance module: review cycles with category ratings,
// quarterly goals with progress tracking, and cycle overview.
// Tabs and dialogs live in sibling files (ReviewsTab, GoalsTab,
// CyclesTab, ReviewDialog, CreateReviewDialog, CreateGoalDialog,
// UpdateGoalDialog).
import { useId } from "react";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { Target } from "lucide-react";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { SegmentedTabPanel, SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { ReviewsTab } from "./ReviewsTab";
import { GoalsTab } from "./GoalsTab";
import { CyclesTab } from "./CyclesTab";
import { PipsTab } from "./PipsTab";

type TabKey = "reviews" | "goals" | "cycles" | "pips";

export default function PerformancePage() {
  const tabsId = useId();
  const session = useTenantSession();
  // URL Batch 3: page tab only (tab param; "reviews" stripped). ReviewsTab
  // filters are URL-backed inside that tab (Batch 4); the other tabs stay local.
  const [tabParam, setTabParam] = useUrlString("tab", "reviews");
  const tab: TabKey =
    tabParam === "goals" || tabParam === "cycles" || tabParam === "pips" ? tabParam : "reviews";

  const planModules = session?.planModules ?? [];
  if (session?.tenant.features?.performance === false || (session && !planModules.includes("performance"))) {
    return (
      <>
        <PageHeader icon={Target} animate title="Performance" description="Run review cycles and track quarterly goals." />
        <RestrictedState what="use performance reviews — it is not enabled on your plan" />
      </>
    );
  }

  return (
    <>
      <PageHeader
        icon={Target}
        title="Performance"
        description="Run structured review cycles, track quarterly goals and keep feedback flowing."
      />
      <SegmentedTabs
        tabs={[
          { key: "reviews", label: "Reviews" },
          { key: "goals", label: "Goals" },
          { key: "cycles", label: "Cycles" },
          { key: "pips", label: "PIPs" },
        ]}
        active={tab}
        onChange={(k) => setTabParam(k)}
        idPrefix={tabsId}
        panelMode="active"
        aria-label="Performance sections"
      />
      <SegmentedTabPanel idPrefix={tabsId} tabKey={tab} activeKey={tab} className="mt-4">
        {tab === "reviews" && <ReviewsTab />}
        {tab === "goals" && <GoalsTab />}
        {tab === "cycles" && <CyclesTab />}
        {tab === "pips" && <PipsTab />}
      </SegmentedTabPanel>
    </>
  );
}
