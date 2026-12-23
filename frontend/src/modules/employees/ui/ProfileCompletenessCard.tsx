"use client";

// Employee detail — profile completeness meter (issue #108). Shows the
// percent of required profile items filled and an actionable list of the
// missing ones: personal/employment items open the employee edit dialog,
// section items jump to the matching section on this tab.

import { useMemo } from "react";
import { ArrowRight, CheckCircle2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { useProfileCompleteness } from "@/modules/employees/services/employee-queries";
import { groupMissingBySection } from "./employee-profile-types";
import { preferredScrollBehavior } from "@/shared/utils/scroll";

const SECTION_TITLES: Record<string, string> = {
  personal: "Personal details",
  employment: "Employment details",
  education: "Education",
  experience: "Experience",
  skills: "Skills",
};

export function ProfileCompletenessCard({
  employeeId,
  onEditPersonal,
}: {
  employeeId: string;
  onEditPersonal: () => void;
}) {
  const query = useProfileCompleteness(employeeId);
  const groups = useMemo(() => groupMissingBySection(query.data?.missing ?? []), [query.data]);

  const jumpToSection = (section: string) => {
    document.getElementById(`profile-section-${section}`)?.scrollIntoView({ behavior: preferredScrollBehavior(), block: "start" });
  };

  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-2">
        <CardTitle as="h3" className="flex items-center justify-between gap-3 text-sm font-medium">
          <span>Profile completeness</span>
          {query.data && (
            <span className="text-sm font-semibold tabular-nums">{query.data.percent}%</span>
          )}
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4 pt-0">
        {query.isLoading ? (
          <Skeleton className="h-16 w-full" />
        ) : query.isError ? (
          <InlineErrorMessage
            message={query.error.message}
            error={query.error}
            onRetry={() => void query.refetch()}
          />
        ) : (
          <>
            <div>
              <div
                role="progressbar"
                aria-label="Profile completeness"
                aria-valuemin={0}
                aria-valuemax={100}
                aria-valuenow={query.data?.percent ?? 0}
                className="h-2 w-full overflow-hidden rounded-full bg-muted"
              >
                <div
                  className="h-full w-full origin-left rounded-full bg-primary transition-transform duration-(--motion-duration-standard) motion-reduce:transition-none"
                  style={{ transform: `scaleX(${(query.data?.percent ?? 0) / 100})` }}
                />
              </div>
              <p className="mt-1.5 text-xs text-muted-foreground">
                {query.data
                  ? `${query.data.completed} of ${query.data.total} required details complete`
                  : null}
              </p>
            </div>

            {groups.length === 0 ? (
              <p className="flex items-center gap-1.5 text-sm text-muted-foreground">
                <CheckCircle2 className="h-4 w-4 text-success" aria-hidden="true" />
                All required profile details are complete.
              </p>
            ) : (
              <div className="space-y-3">
                {groups.map((group) => (
                  <div key={group.section}>
                    <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
                      {SECTION_TITLES[group.section] ?? group.section}
                    </p>
                    <ul className="mt-1.5 flex flex-wrap gap-1.5">
                      {group.items.map((item) => (
                        <li key={item.key}>
                          <Button
                            type="button"
                            size="sm"
                            variant="outline"
                            className="h-7 gap-1 px-2 text-xs font-normal"
                            onClick={() =>
                              item.section === "personal" || item.section === "employment"
                                ? onEditPersonal()
                                : jumpToSection(item.section)
                            }
                          >
                            {item.label}
                            <ArrowRight className="h-3 w-3" aria-hidden="true" />
                          </Button>
                        </li>
                      ))}
                    </ul>
                  </div>
                ))}
              </div>
            )}
          </>
        )}
      </CardContent>
    </Card>
  );
}
