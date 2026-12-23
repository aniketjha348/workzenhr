"use client";

// Organization — reporting-line org chart + people directory.
//
// Upgraded with the patterns from Frappe HR's org chart island:
// - Chart / Directory views and top-to-bottom / left-to-right layouts
// - instant search (matches keep their reporting chain; matched cards ring)
// - collapse/expand per team with Expand all / Collapse all
// - a details popover per person (department, manager, direct reports)
// - view/layout remembered in localStorage (try/catch for blocked storage)
//
// Read-only: opening an employee record needs `employees:read`, passed in as
// `canOpenProfile`; without it no control carries an employee's name.

import { useCallback, useMemo, useState } from "react";
import {
  ChevronDown,
  ChevronRight,
  Info,
  Search,
  X,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { CopyButton } from "@/components/shared/CopyButton";
import { EmptyState } from "@/components/shared/EmptyState";
import { ExportButton } from "@/components/export/export-button";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Segmented } from "@/components/shared/SegmentedTabs";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { useOrgChart } from "@/modules/employees/services/employee-queries";
import { navigate } from "@/components/layout/router.client";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { cn } from "@/shared/utils/cn";
import type { ExportColumn } from "@/lib/export/export-service";
import { CardSkeletonGrid } from "./organization-bits";
import type { ChartNode } from "./organization-types";

type ChartView = "chart" | "directory";
type ChartLayout = "tree" | "list";

const VIEW_KEY = "wzh-org-chart:view";
const LAYOUT_KEY = "wzh-org-chart:layout";
const VIEW_VALUES: readonly ChartView[] = ["chart", "directory"];
const LAYOUT_VALUES: readonly ChartLayout[] = ["tree", "list"];

function readPref<T extends string>(key: string, allowed: readonly T[], fallback: T): T {
  if (typeof window === "undefined") return fallback;
  try {
    const stored = window.localStorage.getItem(key);
    return stored && (allowed as readonly string[]).includes(stored) ? (stored as T) : fallback;
  } catch {
    return fallback;
  }
}

function writePref(key: string, value: string): void {
  try {
    if (typeof window !== "undefined") window.localStorage.setItem(key, value);
  } catch {
    // Storage blocked — the preference applies to this visit only.
  }
}

function matchesQuery(node: ChartNode, query: string): boolean {
  const q = query.trim().toLowerCase();
  if (!q) return true;
  return [node.name, node.employeeCode, node.designationTitle, node.departmentName]
    .filter(Boolean)
    .some((field) => field!.toLowerCase().includes(q));
}

export function OrgChartSection({ canOpenProfile }: { canOpenProfile: boolean }) {
  const chart = useOrgChart();
  // Deep link from an employee record: /app/organization?tab=chart&employee=<id>
  // seeds the search with that person's code so the chart opens on their
  // reporting line. Seeded once; the visitor can search or clear freely after.
  const [focusParam] = useUrlString("employee", "");
  const [seededFocusId, setSeededFocusId] = useState<string | null>(null);
  const refetchChart = chart.refetch;
  const handleRetry = useCallback(() => {
    void refetchChart();
  }, [refetchChart]);

  const [view, setView] = useState<ChartView>(() => readPref(VIEW_KEY, VIEW_VALUES, "chart"));
  const [layout, setLayout] = useState<ChartLayout>(() => readPref(LAYOUT_KEY, LAYOUT_VALUES, "tree"));
  const [query, setQuery] = useState("");
  const [collapsed, setCollapsed] = useState<Set<string>>(new Set());

  function changeView(next: ChartView) {
    setView(next);
    writePref(VIEW_KEY, next);
  }

  function changeLayout(next: ChartLayout) {
    setLayout(next);
    writePref(LAYOUT_KEY, next);
  }

  const nodes = useMemo(() => chart.data?.nodes ?? [], [chart.data]);

  const { roots, childrenMap, byId } = useMemo(() => {
    const byId = new Map(nodes.map((n) => [n.id, n]));
    const kids = new Map<string, ChartNode[]>();
    const topLevel: ChartNode[] = [];
    for (const n of nodes) {
      if (n.managerId && byId.has(n.managerId) && n.managerId !== n.id) {
        const list = kids.get(n.managerId) ?? [];
        list.push(n);
        kids.set(n.managerId, list);
      } else {
        topLevel.push(n);
      }
    }
    const byName = (a: ChartNode, b: ChartNode) => a.name.localeCompare(b.name);
    topLevel.sort(byName);
    for (const list of kids.values()) list.sort(byName);
    return { roots: topLevel, childrenMap: kids, byId };
  }, [nodes]);

  const directoryExportColumns = useMemo<ExportColumn<ChartNode>[]>(
    () => [
      { key: "name", label: "Name" },
      { key: "employeeCode", label: "Code" },
      { key: "designationTitle", label: "Designation" },
      { key: "departmentName", label: "Department" },
      {
        key: "managerId",
        label: "Reports to",
        format: (_value, row) => (row.managerId ? byId.get(row.managerId)?.name ?? "" : ""),
      },
    ],
    [byId],
  );

  // Render-phase seed guarded by the focused id (same pattern as dialog
  // re-seed): only fills an empty search so it never overwrites typing.
  const focusNode = focusParam ? byId.get(focusParam) ?? null : null;
  if (focusNode && seededFocusId !== focusNode.id) {
    setSeededFocusId(focusNode.id);
    setQuery((current) => (current.trim() ? current : focusNode.employeeCode || focusNode.name));
  }

  const trimmedQuery = query.trim();
  const searchActive = trimmedQuery.length > 0;

  // Search keeps every match plus its reporting chain; matched nodes get a ring.
  const { visibleIds, matchedIds } = useMemo(() => {
    if (!searchActive) return { visibleIds: null as Set<string> | null, matchedIds: new Set<string>() };
    const matched = new Set<string>();
    const visible = new Set<string>();
    for (const n of nodes) {
      if (matchesQuery(n, trimmedQuery)) {
        matched.add(n.id);
        visible.add(n.id);
      }
    }
    for (const id of [...matched]) {
      const seen = new Set<string>([id]);
      let managerId = byId.get(id)?.managerId ?? null;
      while (managerId && !seen.has(managerId)) {
        seen.add(managerId);
        visible.add(managerId);
        managerId = byId.get(managerId)?.managerId ?? null;
      }
    }
    return { visibleIds: visible, matchedIds: matched };
  }, [nodes, byId, trimmedQuery, searchActive]);

  const collapsibleIds = useMemo(
    () => [...childrenMap.entries()].filter(([, kids]) => kids.length > 0).map(([id]) => id),
    [childrenMap],
  );

  function toggleCollapse(id: string) {
    setCollapsed((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  function expandAll() {
    setCollapsed(new Set());
  }

  function collapseAll() {
    setCollapsed(new Set(collapsibleIds));
  }

  if (chart.isError) return <InlineErrorMessage message={chart.error.message} error={chart.error} onRetry={handleRetry} />;
  if (chart.isLoading) return <CardSkeletonGrid />;

  const departments = chart.data?.departments ?? [];

  if (roots.length === 0) {
    return <EmptyState title="No employees to chart" description="Add employees with reporting managers to build the org chart." />;
  }

  const directoryRows = nodes
    .filter((n) => matchesQuery(n, trimmedQuery))
    .sort((a, b) => a.name.localeCompare(b.name));

  const chartProps = {
    childrenMap,
    byId,
    canOpenProfile,
    searchActive,
    visibleIds,
    matchedIds,
    collapsed,
    toggleCollapse,
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
        <div className="flex flex-wrap items-center gap-2">
          <Segmented
            aria-label="People view"
            value={view}
            onChange={(value) => changeView(value as ChartView)}
            options={[
              { value: "chart", label: "Org chart" },
              { value: "directory", label: "Directory" },
            ]}
          />
          {view === "chart" && (
            <Segmented
              aria-label="Chart layout"
              value={layout}
              onChange={(value) => changeLayout(value as ChartLayout)}
              options={[
                { value: "tree", label: "Top to bottom" },
                { value: "list", label: "Left to right" },
              ]}
            />
          )}
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <div className="relative w-full sm:w-64">
            <Search
              className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground"
              aria-hidden="true"
            />
            <Input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder={view === "chart" ? "Search people in chart…" : "Search people…"}
              aria-label="Search people"
              className="h-9 bg-card pl-8 pr-8"
            />
            {query && (
              <button
                type="button"
                onClick={() => setQuery("")}
                aria-label="Clear search"
                className="absolute right-2 top-1/2 -translate-y-1/2 rounded p-0.5 text-muted-foreground outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
              >
                <X className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            )}
          </div>
          {view === "chart" && (
            <>
              <Button variant="outline" size="sm" onClick={expandAll} disabled={collapsed.size === 0}>
                Expand all
              </Button>
              <Button
                variant="outline"
                size="sm"
                onClick={collapseAll}
                disabled={collapsibleIds.length === 0 || collapsed.size >= collapsibleIds.length}
              >
                Collapse all
              </Button>
            </>
          )}
          {view === "directory" && directoryRows.length > 0 && (
            <ExportButton
              rows={directoryRows}
              expectedTotal={directoryRows.length}
              columns={directoryExportColumns}
              filename="employee-directory"
              formats={["csv", "excel"]}
              label="Export"
            />
          )}
        </div>
      </div>

      {searchActive && (
        <p role="status" className="text-xs text-muted-foreground">
          {matchedIds.size === 0
            ? "No employees match your search."
            : `${matchedIds.size} of ${nodes.length} ${nodes.length === 1 ? "employee" : "employees"} match`}
        </p>
      )}

      {view === "directory" ? (
        directoryRows.length === 0 ? (
          <p className="rounded-lg border border-dashed px-4 py-10 text-center text-sm text-muted-foreground">
            No employees match your search.
          </p>
        ) : (
          <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3" aria-label="Employee directory">
            {directoryRows.map((node) => (
              <li key={node.id}>
                <DirectoryCard node={node} canOpenProfile={canOpenProfile} />
              </li>
            ))}
          </ul>
        )
      ) : layout === "list" ? (
        <div
          className="rounded-lg border bg-muted/20 p-3 sm:p-4"
          aria-label="Organization chart"
          tabIndex={0}
        >
          {searchActive && matchedIds.size === 0 ? (
            <p className="px-1 py-6 text-center text-sm text-muted-foreground">
              Try a different name, code, department, or designation.
            </p>
          ) : (
            <ul className="space-y-2">
              {(searchActive ? roots.filter((r) => visibleIds?.has(r.id)) : roots).map((root) => (
                <ChartListTree
                  key={root.id}
                  node={root}
                  visited={new Set([root.id])}
                  {...chartProps}
                />
              ))}
            </ul>
          )}
        </div>
      ) : (
        <div
          className="overflow-x-auto rounded-lg border bg-muted/20 p-4 sm:p-6"
          aria-label="Organization chart"
          tabIndex={0}
        >
          {searchActive && matchedIds.size === 0 ? (
            <p className="py-6 text-center text-sm text-muted-foreground">
              Try a different name, code, department, or designation.
            </p>
          ) : (
            <div className="mx-auto flex w-max min-w-full flex-col items-center gap-10">
              {(searchActive ? roots.filter((r) => visibleIds?.has(r.id)) : roots).map((root) => (
                <ChartTreeNode
                  key={root.id}
                  node={root}
                  visited={new Set([root.id])}
                  {...chartProps}
                />
              ))}
            </div>
          )}
        </div>
      )}

      {departments.length > 0 && (
        <div>
          <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-muted-foreground">Departments</p>
          <div className="flex flex-wrap gap-1.5">
            {departments.map((d) => {
              const count = nodes.filter((n) => n.departmentName === d.name).length;
              return (
                <Badge key={d.id} variant="outline" className="text-xs">
                  {d.name}
                  {count > 0 ? ` · ${count}` : ""}
                </Badge>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}

interface TreeProps {
  childrenMap: Map<string, ChartNode[]>;
  byId: Map<string, ChartNode>;
  canOpenProfile: boolean;
  searchActive: boolean;
  visibleIds: Set<string> | null;
  matchedIds: Set<string>;
  collapsed: Set<string>;
  toggleCollapse: (id: string) => void;
}

function visibleChildren(nodeId: string, visited: Set<string>, props: TreeProps): ChartNode[] {
  return (props.childrenMap.get(nodeId) ?? []).filter(
    (child) => !visited.has(child.id) && (!props.visibleIds || props.visibleIds.has(child.id)),
  );
}

function managedChildren(nodeId: string, visited: Set<string>, props: TreeProps): ChartNode[] {
  // Full direct-report list for the details popover — unaffected by search/collapse.
  return (props.childrenMap.get(nodeId) ?? []).filter((child) => !visited.has(child.id));
}

function NodeCard({
  node,
  managerName,
  reportsCount,
  matched,
  canOpenProfile,
  className,
}: {
  node: ChartNode;
  managerName: string | null;
  reportsCount: number;
  matched: boolean;
  canOpenProfile: boolean;
  className?: string;
}) {
  const content = (
    <>
      <UserAvatar name={node.name} className="mx-auto h-9 w-9" />
      <p className="mt-1.5 truncate text-sm font-medium leading-tight">{node.name}</p>
      <p className="mt-0.5 truncate text-xs leading-tight text-muted-foreground">
        {node.designationTitle ?? "No designation"}
      </p>
      {node.departmentName && (
        <span className="mt-1.5 inline-block max-w-full truncate rounded-full bg-muted px-2 py-0.5 text-xs text-muted-foreground">
          {node.departmentName}
        </span>
      )}
    </>
  );

  return (
    <div
      className={cn(
        "relative w-48 rounded-lg border bg-card p-3 text-center shadow-xs transition-colors",
        matched && "border-primary ring-2 ring-primary/40",
        canOpenProfile && "hover:border-primary/50 hover:shadow-md",
        className,
      )}
    >
      {canOpenProfile ? (
        <button
          type="button"
          onClick={() => navigate(`/app/employees/${node.id}`)}
          className="block w-full rounded-md text-center outline-none focus-visible:ring-2 focus-visible:ring-ring"
          title={`${node.name} · ${node.employeeCode}`}
        >
          {content}
        </button>
      ) : (
        <div title={`${node.name} · ${node.employeeCode}`}>{content}</div>
      )}
      <NodeDetails
        node={node}
        managerName={managerName}
        reportsCount={reportsCount}
        canOpenProfile={canOpenProfile}
        className="absolute right-1.5 top-1.5"
      />
    </div>
  );
}

function NodeDetails({
  node,
  managerName,
  reportsCount,
  canOpenProfile,
  className,
}: {
  node: ChartNode;
  managerName: string | null;
  reportsCount: number;
  canOpenProfile: boolean;
  className?: string;
}) {
  return (
    <Popover>
      <PopoverTrigger asChild>
        <button
          type="button"
          aria-label="Employee details"
          title="Employee details"
          className={cn(
            "inline-flex h-6 w-6 items-center justify-center rounded-md text-muted-foreground outline-none transition-colors hover:bg-accent hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring",
            className,
          )}
        >
          <Info className="h-3.5 w-3.5" aria-hidden="true" />
        </button>
      </PopoverTrigger>
      <PopoverContent align="center" aria-label={`Employee details: ${node.name}`} className="w-64 p-3 text-left">
        <p className="text-sm font-semibold">{node.name}</p>
        <p className="mt-0.5 flex flex-wrap items-center gap-1 text-xs text-muted-foreground">
          <span className="inline-flex items-center gap-1">
            {node.employeeCode}
            <CopyButton text={node.employeeCode} label="employee code" />
          </span>
          {node.designationTitle ? <span>· {node.designationTitle}</span> : null}
        </p>
        <dl className="mt-3 space-y-1.5 text-xs">
          {node.departmentName && (
            <div className="flex justify-between gap-3">
              <dt className="text-muted-foreground">Department</dt>
              <dd className="truncate font-medium">{node.departmentName}</dd>
            </div>
          )}
          <div className="flex justify-between gap-3">
            <dt className="text-muted-foreground">Reports to</dt>
            <dd className="truncate font-medium">{managerName ?? "—"}</dd>
          </div>
          <div className="flex justify-between gap-3">
            <dt className="text-muted-foreground">Direct reports</dt>
            <dd className="shrink-0 font-medium tabular-nums">{reportsCount}</dd>
          </div>
        </dl>
        {canOpenProfile && (
          <Button size="sm" className="mt-3 w-full" onClick={() => navigate(`/app/employees/${node.id}`)}>
            Open profile
          </Button>
        )}
      </PopoverContent>
    </Popover>
  );
}

function ChartTreeNode({ node, visited, ...props }: { node: ChartNode; visited: Set<string> } & TreeProps) {
  const kids = visibleChildren(node.id, visited, props);
  const allKids = managedChildren(node.id, visited, props);
  const hasKids = kids.length > 0;
  const open = props.searchActive || !props.collapsed.has(node.id);
  const matched = props.matchedIds.has(node.id);
  const managerName = node.managerId ? props.byId.get(node.managerId)?.name ?? null : null;

  return (
    <div className="flex flex-col items-center">
      <NodeCard
        node={node}
        managerName={managerName}
        reportsCount={allKids.length}
        matched={matched}
        canOpenProfile={props.canOpenProfile}
      />

      {hasKids && (
        <div className="mt-2 flex flex-col items-center">
          <button
            type="button"
            onClick={() => props.toggleCollapse(node.id)}
            aria-expanded={open}
            className="inline-flex items-center gap-1 rounded-full border bg-card px-2 py-0.5 text-xs font-medium text-muted-foreground outline-none transition-colors hover:bg-accent hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
          >
            <ChevronDown
              className={cn("h-3.5 w-3.5 transition-transform", !open && "-rotate-90")}
              aria-hidden="true"
            />
            {allKids.length} {allKids.length === 1 ? "report" : "reports"}
          </button>
        </div>
      )}

      {hasKids && open && (
        <>
          <div className="h-6 w-px bg-border" />
          <div className="flex items-start">
            {kids.map((child, i) => (
              <div key={child.id} className="relative flex flex-col items-center px-3 pt-6">
                {/* Horizontal rail halves at the top edge (first/last children omit the outer half). */}
                {i > 0 && <span className="absolute left-0 top-0 h-px w-1/2 bg-border" />}
                {i < kids.length - 1 && <span className="absolute right-0 top-0 h-px w-1/2 bg-border" />}
                {/* Vertical drop from the rail to the child card. */}
                <span className="absolute left-1/2 top-0 h-6 w-px -translate-x-1/2 bg-border" />
                <ChartTreeNode node={child} visited={new Set(visited).add(child.id)} {...props} />
              </div>
            ))}
          </div>
        </>
      )}
    </div>
  );
}

function ChartListTree({ node, visited, ...props }: { node: ChartNode; visited: Set<string> } & TreeProps) {
  const kids = visibleChildren(node.id, visited, props);
  const allKids = managedChildren(node.id, visited, props);
  const hasKids = kids.length > 0;
  const open = props.searchActive || !props.collapsed.has(node.id);
  const matched = props.matchedIds.has(node.id);
  const managerName = node.managerId ? props.byId.get(node.managerId)?.name ?? null : null;

  return (
    <li>
      <div
        className={cn(
          "flex items-center gap-2 rounded-lg border bg-card p-2 shadow-xs",
          matched && "border-primary ring-2 ring-primary/40",
        )}
      >
        {hasKids ? (
          <button
            type="button"
            onClick={() => props.toggleCollapse(node.id)}
            aria-expanded={open}
            aria-label={open ? "Collapse team" : "Expand team"}
            className="inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-md text-muted-foreground outline-none transition-colors hover:bg-accent hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
          >
            <ChevronRight
              className={cn("h-4 w-4 transition-transform", open && "rotate-90")}
              aria-hidden="true"
            />
          </button>
        ) : (
          <span className="h-7 w-7 shrink-0" aria-hidden="true" />
        )}
        <UserAvatar name={node.name} className="h-8 w-8" />
        <div className="min-w-0 flex-1">
          {props.canOpenProfile ? (
            <button
              type="button"
              onClick={() => navigate(`/app/employees/${node.id}`)}
              className="block max-w-full truncate rounded text-left text-sm font-medium outline-none hover:underline focus-visible:ring-2 focus-visible:ring-ring"
              title={`${node.name} · ${node.employeeCode}`}
            >
              {node.name}
            </button>
          ) : (
            <p className="truncate text-sm font-medium" title={`${node.name} · ${node.employeeCode}`}>
              {node.name}
            </p>
          )}
          <p className="truncate text-xs text-muted-foreground">
            {[node.designationTitle, node.employeeCode].filter(Boolean).join(" · ")}
          </p>
        </div>
        {node.departmentName && (
          <Badge variant="outline" className="hidden text-xs sm:inline-flex">
            {node.departmentName}
          </Badge>
        )}
        <NodeDetails
          node={node}
          managerName={managerName}
          reportsCount={allKids.length}
          canOpenProfile={props.canOpenProfile}
        />
      </div>

      {hasKids && open && (
        <ul className="ml-3 mt-2 space-y-2 border-l border-border pl-3 sm:ml-4 sm:pl-4">
          {kids.map((child) => (
            <ChartListTree key={child.id} node={child} visited={new Set(visited).add(child.id)} {...props} />
          ))}
        </ul>
      )}
    </li>
  );
}

function DirectoryCard({ node, canOpenProfile }: { node: ChartNode; canOpenProfile: boolean }) {
  const content = (
    <>
      <UserAvatar name={node.name} className="h-9 w-9" />
      <div className="min-w-0 flex-1">
        <p className="truncate text-sm font-medium">{node.name}</p>
        <p className="truncate text-xs text-muted-foreground">
          {[node.employeeCode, node.designationTitle].filter(Boolean).join(" · ")}
        </p>
        {node.departmentName && (
          <Badge variant="outline" className="mt-1.5 text-xs">
            {node.departmentName}
          </Badge>
        )}
      </div>
    </>
  );

  if (!canOpenProfile) {
    return <div className="flex w-full items-start gap-3 rounded-lg border bg-card p-3 shadow-xs">{content}</div>;
  }

  return (
    <button
      type="button"
      onClick={() => navigate(`/app/employees/${node.id}`)}
      className="flex w-full items-start gap-3 rounded-lg border bg-card p-3 text-left shadow-xs outline-none transition-colors hover:border-primary/50 focus-visible:ring-2 focus-visible:ring-ring"
      title={`${node.name} · ${node.employeeCode}`}
    >
      {content}
    </button>
  );
}
