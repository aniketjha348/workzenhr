"use client";

// ESS — announcements card.
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { useMemo } from "react";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { EmptyState } from "@/components/shared/EmptyState";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { navigate } from "@/components/layout/router.client";
import { timeAgo } from "@/shared/utils/format";
import type { AnnouncementDTO } from "@/modules/communications/types";


export function AnnouncementsCard({ announcements }: { announcements: AnnouncementDTO[] }) {
  const top3 = useMemo(() => announcements.slice(0, 3), [announcements]);
  return (
    <Card className="shadow-xs">
      <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
        <CardTitle as="h3" className="text-sm font-medium">Announcements</CardTitle>
        <button onClick={() => navigate("/app/announcements")} className="text-xs font-semibold text-primary hover:underline">
          All announcements
        </button>
      </CardHeader>
      <CardContent>
        {top3.length === 0 ? (
          <EmptyState title="No announcements published yet." className="py-6" />
        ) : (
          <ul className="space-y-4">
            {top3.map((a) => (
              <li key={a.id}>
                <div className="flex items-center gap-2">
                  {(a.priority === "HIGH" || a.priority === "URGENT") && <StatusBadge value={a.priority} />}
                  <p className="truncate text-sm font-medium">{a.title}</p>
                </div>
                <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{a.body}</p>
                <p className="mt-1 text-xs text-muted-foreground/80">{timeAgo(a.publishedAt)}</p>
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}
