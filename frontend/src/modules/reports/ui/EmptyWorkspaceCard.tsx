"use client";

// Dashboard first-run state: the workspace has no employees yet.
//
// Without this, an empty tenant renders six zero KPIs plus four "no data"
// cards, which reads as broken rather than new. Enterprise onboarding pattern:
// name the next action, give the exact entry points, never invent numbers.
import { ArrowRight, Network, Sparkles, Upload, UserPlus } from "lucide-react";
import { Button } from "@/components/ui/button";
import { navigate } from "@/components/layout/router.client";

export function EmptyWorkspaceCard({
  canAddEmployees,
  canManageOrg,
}: {
  canAddEmployees: boolean;
  canManageOrg: boolean;
}) {
  return (
    <section
      aria-labelledby="empty-workspace-title"
      className="overflow-hidden rounded-lg border bg-card shadow-card"
    >
      <div className="border-b bg-primary/[0.04] px-5 py-4 sm:px-6">
        <p className="flex items-center gap-1.5 text-2xs font-semibold uppercase tracking-[0.1em] text-primary-strong">
          <Sparkles className="h-3.5 w-3.5" aria-hidden="true" />
          Getting started
        </p>
        <h2 id="empty-workspace-title" className="mt-1.5 text-lg font-semibold tracking-tight">
          Your workspace is ready — add your first people
        </h2>
        <p className="mt-1 max-w-2xl text-sm text-muted-foreground">
          Attendance, headcount, leave, payroll and hiring all read from employee records, so this
          dashboard fills in as soon as your first employee exists.
        </p>
      </div>

      <div className="flex flex-wrap items-center gap-2 px-5 py-4 sm:px-6">
        {canAddEmployees && (
          <Button type="button" onClick={() => navigate("/app/employees?action=new")}>
            <UserPlus className="mr-1.5 h-4 w-4" aria-hidden="true" />
            Add employee
          </Button>
        )}
        {canAddEmployees && (
          <Button type="button" variant="outline" onClick={() => navigate("/app/employees?action=import")}>
            <Upload className="mr-1.5 h-4 w-4" aria-hidden="true" />
            Import from CSV
          </Button>
        )}
        {canManageOrg && (
          <Button type="button" variant="outline" onClick={() => navigate("/app/organization?tab=departments")}>
            <Network className="mr-1.5 h-4 w-4" aria-hidden="true" />
            Set up organization
          </Button>
        )}
        {!canAddEmployees && !canManageOrg && (
          <p className="flex items-center gap-1.5 text-sm text-muted-foreground">
            Ask a workspace owner or HR admin to add employees.
            <ArrowRight className="h-4 w-4" aria-hidden="true" />
          </p>
        )}
      </div>
    </section>
  );
}
