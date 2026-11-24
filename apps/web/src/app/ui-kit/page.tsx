"use client";

import {
  Badge,
  Button,
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
  EmptyState,
  FeedbackProvider,
  MetricCard,
  PageHeader,
  ProgressBar,
  QuickActionCard,
  StatusBadge,
  Tabs,
  useFeedback,
  cn,
} from "@/components/common";
import { Users } from "lucide-react";

function UiKitPreview() {
  const feedback = useFeedback();

  return (
    <div className="mx-auto max-w-6xl space-y-6 p-6">
      <PageHeader
        icon={Users}
        title="WorkZen UI Kit"
        description="Live preview of the shared @workzen/ui package."
        actions={<Badge tone="success">Connected</Badge>}
      />

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <MetricCard label="Employees" value={128} trend="up" trendValue="8%" icon={Users} />
        <Card>
          <CardHeader>
            <CardTitle>Statuses</CardTitle>
            <CardDescription>Shared HR status tones</CardDescription>
          </CardHeader>
          <CardContent className="flex flex-wrap gap-2">
            <StatusBadge status="ACTIVE" />
            <StatusBadge status="PENDING" />
            <StatusBadge status="REJECTED" />
          </CardContent>
        </Card>
        <Card>
          <CardHeader><CardTitle>Progress</CardTitle></CardHeader>
          <CardContent className="space-y-2">
            <p className="text-xs text-stone-500">Payroll approvals</p>
            <ProgressBar value={7} max={10} label="Payroll approvals" />
          </CardContent>
        </Card>
        <Card>
          <CardHeader><CardTitle>Actions</CardTitle></CardHeader>
          <CardContent className="flex flex-wrap gap-2">
            <Button size="sm" onClick={() => feedback.success("Saved", "Package feedback works.")}>Toast</Button>
            <Button size="sm" variant="outline" onClick={() => feedback.showConfirm({ title: "Confirm?", description: "Shared confirm dialog.", onConfirm: () => feedback.info("Confirmed") })}>Confirm</Button>
          </CardContent>
        </Card>
      </div>

      <Tabs
        items={[
          { key: "actions", label: "Quick actions", content: (
            <div className="grid gap-3 sm:grid-cols-3">
              <QuickActionCard title="Employees" description="Directory and profiles" icon={Users} onClick={() => feedback.info("Employees")} />
              <QuickActionCard title="Payroll" description="Runs and payslips" icon={Users} onClick={() => feedback.info("Payroll")} />
              <QuickActionCard title="Reports" description="Analytics and exports" icon={Users} onClick={() => feedback.info("Reports")} />
            </div>
          ) },
          { key: "empty", label: "Empty state", content: <EmptyState title="Nothing here" description="Shared empty state from @workzen/ui." /> },
        ]}
      />

      <p className={cn("text-xs text-stone-500")}>Shared UI source: apps/web/src/components/common · editable in this app</p>
    </div>
  );
}

export default function UiKitPage() {
  return (
    <FeedbackProvider>
      <UiKitPreview />
    </FeedbackProvider>
  );
}
