"use client";

// Extracted from tenant-app.tsx in Wave 20 (plan section 6).
// ERP portal header profile menu: brand avatar + name + chevron trigger,
// dropdown with a user card (name, email, role) and workspace actions.
import { ChevronDown, HelpCircle, LogOut, Moon, Settings, Sun, UserCog, UserRound } from "lucide-react";
import { useTheme } from "next-themes";
import { navigate } from "@/components/layout/router.client";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuLabel,
  DropdownMenuSeparator, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { ROLE_LABELS } from "@/shared/constants/app-constants";
import { statusLabel, initials } from "@/shared/utils/format";

function roleLabel(role?: string): string {
  if (!role) return "Member";
  return ROLE_LABELS[role] ?? statusLabel(role);
}

export function ProfileMenu({
  onLogout,
  onOpenHelp,
  name,
  email,
  role,
  canOpenSettings = true,
  canOpenEss = true,
}: {
  onLogout: () => void;
  onOpenHelp?: () => void;
  name?: string;
  email?: string;
  role?: string;
  /** Hide Settings when the user has no settings/roles/audit permission. */
  canOpenSettings?: boolean;
  /** Hide My workspace when the user lacks ess:access. */
  canOpenEss?: boolean;
}) {
  const { theme, resolvedTheme, setTheme } = useTheme();
  const isDark = (resolvedTheme ?? theme) === "dark";
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button
          type="button"
          aria-label="Account menu"
          className="flex h-10 items-center gap-2 rounded-lg p-1.5 text-left outline-none transition-colors hover:bg-muted focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11 max-sm:justify-center max-sm:p-0"
        >
          <span
            aria-hidden="true"
            className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-primary text-sm font-medium text-primary-foreground"
          >
            {initials(name)}
          </span>
          <span className="hidden max-w-36 truncate text-sm font-medium text-foreground lg:block">{name}</span>
          <ChevronDown className="hidden h-4 w-4 shrink-0 text-muted-foreground lg:block" aria-hidden="true" />
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-56 overflow-hidden">
        <DropdownMenuLabel className="p-0 font-normal">
          <div className="border-b border-border p-3">
            <p className="truncate text-sm font-medium text-foreground">{name}</p>
            <p className="truncate text-xs text-muted-foreground">{email}</p>
            <p className="mt-1 text-xs font-medium text-primary-strong">{roleLabel(role)}</p>
          </div>
        </DropdownMenuLabel>
        <div className="py-1">
          {canOpenEss && (
            <DropdownMenuItem onClick={() => navigate("/app/ess")} className="gap-3 px-3 py-2 max-sm:min-h-11">
              <UserRound className="h-4 w-4" aria-hidden="true" /> My workspace
            </DropdownMenuItem>
          )}
          <DropdownMenuItem onClick={() => navigate("/app/account")} className="gap-3 px-3 py-2 max-sm:min-h-11">
            <UserCog className="h-4 w-4" aria-hidden="true" /> My account
          </DropdownMenuItem>
          {canOpenSettings && (
            <DropdownMenuItem onClick={() => navigate("/app/settings")} className="gap-3 px-3 py-2 max-sm:min-h-11">
              <Settings className="h-4 w-4" aria-hidden="true" /> Settings
            </DropdownMenuItem>
          )}
          <DropdownMenuItem className="gap-3 px-3 py-2 max-sm:min-h-11 sm:hidden" onClick={() => setTheme(isDark ? "light" : "dark")}>
            {isDark ? <Sun className="h-4 w-4" aria-hidden="true" /> : <Moon className="h-4 w-4" aria-hidden="true" />}
            {isDark ? "Light theme" : "Dark theme"}
          </DropdownMenuItem>
          {onOpenHelp && (
            <DropdownMenuItem className="gap-3 px-3 py-2 max-sm:min-h-11 sm:hidden" onClick={onOpenHelp}>
              <HelpCircle className="h-4 w-4" aria-hidden="true" /> Help & shortcuts
            </DropdownMenuItem>
          )}
        </div>
        <DropdownMenuSeparator className="my-0" />
        <div className="py-1">
          <DropdownMenuItem
            onClick={onLogout}
            className="gap-3 px-3 py-2 max-sm:min-h-11 text-danger focus:bg-danger/10 focus:text-danger"
          >
            <LogOut className="h-4 w-4" aria-hidden="true" /> Sign out
          </DropdownMenuItem>
        </div>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
