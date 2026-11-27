"use client"
// New-workspace setup path. Shown only when the tenant has zero active
// employees, so a fresh org never sees a misleading 0/0 attendance dashboard.
import { ArrowRight, Building2, CalendarDays, ClipboardCheck, ClipboardList, UserCheck, Users, Wallet } from "lucide-react"
import { Panel } from "@/components/hrms/primitives"

const SETUP_STEPS = [
  { label: "Complete company profile", go: "settings", icon: Building2, perm: "settings:manage" },
  { label: "Configure departments and teams", go: "org", icon: Users, perm: "org:read" },
  { label: "Add or import employees", go: "employees", icon: UserCheck, perm: "employees:read" },
  { label: "Configure attendance", go: "attendance", icon: ClipboardCheck, perm: "attendance:read" },
  { label: "Configure leave policies", go: "leave", icon: CalendarDays, perm: "leave:read" },
  { label: "Configure payroll", go: "payroll", icon: Wallet, perm: "payroll:read" },
] as const

export function SetupChecklist({ go, perms }: { go: (r: string) => void; perms: Set<string> }) {
  const steps = SETUP_STEPS.filter((s) => perms.has(s.perm))
  if (steps.length === 0) {
    return (
      <Panel className="p-5 sm:p-6">
        <h2 className="text-lg font-semibold tracking-tight text-foreground">Workspace is ready</h2>
        <p className="mt-1 text-sm text-muted-foreground">No employees have been added yet. Your manager or HR admin will set up the workspace.</p>
      </Panel>
    )
  }
  return (
    <Panel className="p-5 sm:p-6">
      <div className="max-w-2xl">
        <span className="inline-flex items-center gap-2 rounded-md bg-primary/10 px-2.5 py-1 text-xs font-semibold text-primary">
          <ClipboardList className="h-3.5 w-3.5" aria-hidden /> Getting started
        </span>
        <h2 className="mt-3 text-lg font-semibold tracking-tight text-foreground">Set up your workspace</h2>
        <p className="mt-1 text-sm text-muted-foreground">
          Add your first employees to unlock attendance, leave and payroll insights. These steps are available now.
        </p>
        <ol className="mt-5 grid gap-2 sm:grid-cols-2">
          {steps.map((step, i) => (
            <li key={step.go}>
              <button
                type="button"
                onClick={() => go(step.go)}
                className="flex w-full items-center gap-3 rounded-lg border border-border/60 px-3 py-2.5 text-left transition-colors hover:bg-muted/50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
              >
                <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-md bg-muted text-xs font-semibold tabular-nums text-muted-foreground">{i + 1}</span>
                <step.icon className="h-4 w-4 shrink-0 text-primary" aria-hidden />
                <span className="min-w-0 flex-1 truncate text-sm text-foreground">{step.label}</span>
                <ArrowRight className="h-3.5 w-3.5 shrink-0 text-muted-foreground" aria-hidden />
              </button>
            </li>
          ))}
        </ol>
      </div>
    </Panel>
  )
}
