"use client";

// Workspace-level "Create" menu (Zoho/Linear pattern): the topbar stays the
// single place to start the most common records without hunting the sidebar.
import { ChevronDown, Plus } from "lucide-react";
import { navigate } from "@/components/layout/router.client";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { quickActionsFor } from "@/modules/tenant-workspace/services/quick-actions";
import { cn } from "@/shared/utils/cn";

export function QuickCreateMenu({
  permissions,
  features,
  planModules,
  className,
}: {
  permissions: string[];
  features: Record<string, boolean>;
  planModules: string[];
  className?: string;
}) {
  const actions = quickActionsFor(permissions, features, planModules);
  if (actions.length === 0) return null;

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button
          type="button"
          aria-label="Create"
          className={cn(
            "inline-flex h-9 w-9 items-center justify-center gap-1.5 rounded-md border border-input bg-background px-0 text-sm font-medium shadow-card transition-colors duration-(--motion-duration-fast) hover:border-primary/30 hover:bg-accent focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11 sm:w-auto sm:px-2 xl:px-3",
            className,
          )}
        >
          <Plus className="h-4 w-4" aria-hidden="true" />
          <span className="hidden xl:inline">Create</span>
          <ChevronDown className="hidden h-3 w-3 opacity-60 xl:block" aria-hidden="true" />
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-64">
        <DropdownMenuLabel className="text-2xs font-semibold uppercase tracking-wider text-muted-foreground">
          Quick create
        </DropdownMenuLabel>
        <DropdownMenuSeparator />
        {actions.map((action) => {
          const Icon = action.icon;
          return (
            <DropdownMenuItem
              key={action.to}
              onClick={() => navigate(action.to)}
              className="gap-2.5 py-2"
            >
              <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-md bg-primary/10 text-primary-strong">
                <Icon className="h-3.5 w-3.5" aria-hidden="true" />
              </span>
              <span className="min-w-0 flex-1">
                <span className="block text-compact font-medium">{action.label}</span>
                <span className="block truncate text-2xs text-muted-foreground">{action.description}</span>
              </span>
            </DropdownMenuItem>
          );
        })}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
