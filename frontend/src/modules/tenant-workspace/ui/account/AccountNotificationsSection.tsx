"use client";

// My account > Notifications (issue #49): the same per-kind in-app
// preferences as the inbox, plus the mandatory-vs-optional distinction.

import { NotificationPreferencesCard } from "@/modules/notifications/ui/NotificationPreferencesCard";

export function AccountNotificationsSection() {
  return (
    <div className="grid gap-4 lg:max-w-4xl">
      <NotificationPreferencesCard description="Choose which kinds of in-app notifications you want. Optional alerts can be switched off; mandatory security messages cannot." />
    </div>
  );
}
