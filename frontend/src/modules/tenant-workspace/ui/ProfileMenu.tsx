"use client";

// Extracted from tenant-app.tsx in Wave 20 (plan section 6).
import { ChevronDown, LogOut, Settings, UserRound } from "lucide-react";
import { navigate } from "@/components/layout/router.client";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuLabel,
  DropdownMenuSeparator, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { statusLabel } from "@/shared/utils/format";

export function ProfileMenu({ onLogout, name, email, role }: { onLogout: () => void; name?: string; email?: string; role?: string }) {
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button
          type="button"
          className="flex h-9 items-center gap-2 rounded-md p-1 pr-1.5 text-left outline-none transition-colors hover:bg-accent focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11 max-sm:justify-center max-sm:p-0"
          aria-label="Account menu"
        >
          <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-primary/10 text-xs font-semibold text-primary max-sm:h-11 max-sm:w-11 max-sm:text-sm">
            {(name ?? "?").split(/\s+/).slice(0, 2).map((w) => w[0]?.toUpperCase()).join("")}
          </span>
          <span className="hidden min-w-0 flex-col leading-tight md:flex">
            <span className="max-w-36 truncate text-sm font-medium">{name}</span>
            <span className="max-w-36 truncate text-2xs text-muted-foreground">{role ? statusLabel(role) : "Member"}</span>
          </span>
          <ChevronDown className="hidden h-3.5 w-3.5 shrink-0 text-muted-foreground md:block" aria-hidden="true" />
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-56">
        <DropdownMenuLabel>
          <p className="text-sm font-medium">{name}</p>
          <p className="truncate text-xs font-normal text-muted-foreground">{email}</p>
        </DropdownMenuLabel>
        <DropdownMenuSeparator />
        <DropdownMenuItem onClick={() => navigate("/app/ess")}>
          <UserRound className="mr-2 h-4 w-4" aria-hidden="true" /> My workspace
        </DropdownMenuItem>
        <DropdownMenuItem onClick={() => navigate("/app/settings")}>
          <Settings className="mr-2 h-4 w-4" aria-hidden="true" /> Settings
        </DropdownMenuItem>
        <DropdownMenuSeparator />
        <DropdownMenuItem onClick={onLogout} className="text-danger focus:text-danger">
          <LogOut className="mr-2 h-4 w-4" aria-hidden="true" /> Sign out
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
