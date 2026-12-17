"use client";

// Organization — read-only reporting-line org chart, extracted from
// `OrganizationPage.tsx` (behavior-preserving split).

import { useCallback, useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { Badge } from "@/components/ui/badge";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { api } from "@/shared/middleware/client-api.client";
import { navigate } from "@/components/layout/router.client";
import { cn } from "@/shared/utils/cn";
import { CardSkeletonGrid } from "./organization-bits";
import type { ChartNode, OrgChartDTO } from "./organization-types";

export function OrgChartSection({ canOpenProfile }: { canOpenProfile: boolean }) {
  const chart = useQuery({
    queryKey: ["tenant", "org-chart"],
    queryFn: () => api.get<OrgChartDTO>("/api/v1/tenant/org-chart"),
  });
  const refetchChart = chart.refetch;
  const handleRetry = useCallback(() => {
    void refetchChart();
  }, [refetchChart]);

  const { roots, childrenMap, deptCounts } = useMemo(() => {
    const nodes = chart.data?.nodes ?? [];
    const byId = new Set(nodes.map((n) => n.id));
    const kids = new Map<string, ChartNode[]>();
    const topLevel: ChartNode[] = [];
    for (const n of nodes) {
      if (n.managerId && byId.has(n.managerId)) {
        const list = kids.get(n.managerId) ?? [];
        list.push(n);
        kids.set(n.managerId, list);
      } else {
        topLevel.push(n);
      }
    }
    const counts = new Map<string, number>();
    for (const n of nodes) {
      if (n.departmentName) counts.set(n.departmentName, (counts.get(n.departmentName) ?? 0) + 1);
    }
    return { roots: topLevel, childrenMap: kids, deptCounts: counts };
  }, [chart.data]);

  if (chart.isError) return <InlineErrorMessage message={chart.error.message} error={chart.error} onRetry={handleRetry} />;
  if (chart.isLoading) return <CardSkeletonGrid />;

  const departments = chart.data?.departments ?? [];

  if (roots.length === 0) {
    return <EmptyState title="No employees to chart" description="Add employees with reporting managers to build the org chart." />;
  }

  return (
    <div className="space-y-6">
      <div className="overflow-x-auto rounded-lg border bg-muted/20 p-6" aria-label="Organization chart" tabIndex={0}>
        <div className="mx-auto flex w-max min-w-full flex-col items-center gap-10">
          {roots.map((root) => (
            <OrgNode
              key={root.id}
              node={root}
              childrenMap={childrenMap}
              visited={new Set([root.id])}
              canOpenProfile={canOpenProfile}
            />
          ))}
        </div>
      </div>

      {departments.length > 0 && (
        <div>
          <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-muted-foreground">Departments</p>
          <div className="flex flex-wrap gap-1.5">
            {departments.map((d) => (
              <Badge key={d.id} variant="outline" className="text-xs">
                {d.name}
                {deptCounts.get(d.name) ? ` · ${deptCounts.get(d.name)}` : ""}
              </Badge>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}

function OrgNode({
  node, childrenMap, visited, canOpenProfile,
}: {
  node: ChartNode;
  childrenMap: Map<string, ChartNode[]>;
  visited: Set<string>;
  canOpenProfile: boolean;
}) {
  const children = (childrenMap.get(node.id) ?? []).filter((c) => !visited.has(c.id));

  const cardContent = (
    <>
      <UserAvatar name={node.name} className="mx-auto h-9 w-9" />
      <p className="mt-1.5 truncate text-sm font-medium leading-tight">{node.name}</p>
      <p className="mt-0.5 truncate text-xs leading-tight text-muted-foreground">{node.designationTitle ?? "No designation"}</p>
      {node.departmentName && (
        <span className="mt-1.5 inline-block max-w-full truncate rounded-full bg-muted px-2 py-0.5 text-xs text-muted-foreground">
          {node.departmentName}
        </span>
      )}
    </>
  );
  const cardClassName = cn(
    "w-44 rounded-lg border bg-card p-3 text-center shadow-xs transition-colors",
    canOpenProfile && "hover:border-primary/50 hover:shadow-md"
  );

  return (
    <div className="flex flex-col items-center">
      {canOpenProfile ? (
        <button
          onClick={() => navigate(`/app/employees/${node.id}`)}
          className={cardClassName}
          title={`${node.name} · ${node.employeeCode}`}
        >
          {cardContent}
        </button>
      ) : (
        <div className={cardClassName} title={`${node.name} · ${node.employeeCode}`}>
          {cardContent}
        </div>
      )}

      {children.length > 0 && (
        <>
          <div className="h-6 w-px bg-border" />
          <div className="flex items-start">
            {children.map((child, i) => (
              <div key={child.id} className="relative flex flex-col items-center px-3 pt-6">
                {/* Horizontal rail halves at the top edge (first/last children omit the outer half). */}
                {i > 0 && <span className="absolute left-0 top-0 h-px w-1/2 bg-border" />}
                {i < children.length - 1 && <span className="absolute right-0 top-0 h-px w-1/2 bg-border" />}
                {/* Vertical drop from the rail to the child card. */}
                <span className="absolute left-1/2 top-0 h-6 w-px -translate-x-1/2 bg-border" />
                <OrgNode
                  node={child}
                  childrenMap={childrenMap}
                  visited={new Set(visited).add(child.id)}
                  canOpenProfile={canOpenProfile}
                />
              </div>
            ))}
          </div>
        </>
      )}
    </div>
  );
}
