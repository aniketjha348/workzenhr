"use client";

// Employees directory — sortable column header and per-row action menu.
// Split from EmployeesPage.tsx (behavior-preserving).
import { ArrowDown, ArrowUp, ArrowUpDown, MoreHorizontal } from "lucide-react";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuLabel, DropdownMenuSeparator, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import type { EmployeeDTO } from "@/modules/employees/types";
import type { StatusAction } from "./EmployeeStatusDialog";

export function SortHeader({
  label,
  active,
  dir,
  onClick,
  ariaSort,
}: {
  label: string;
  active: boolean;
  dir: "asc" | "desc";
  onClick: () => void;
  ariaSort?: "ascending" | "descending" | "none";
}) {
  const Icon = !active ? ArrowUpDown : dir === "asc" ? ArrowUp : ArrowDown;
  const current = ariaSort && ariaSort !== "none" ? ariaSort : active ? (dir === "asc" ? "ascending" : "descending") : undefined;
  return (
    <button
      type="button"
      onClick={onClick}
      aria-label={`Sort by ${label}${current ? `, currently ${current}` : ""}`}
      className="inline-flex items-center gap-1 transition-colors hover:text-foreground"
    >
      {label}
      <Icon aria-hidden="true" className={active ? "h-3 w-3 text-primary-strong" : "h-3 w-3 opacity-50"} />
    </button>
  );
}

export function RowMenu({
  employee, canWrite, onView, onEdit, onReset, onStatus,
}: {
  employee: EmployeeDTO;
  canWrite: boolean;
  onView: () => void;
  onEdit: () => void;
  onReset: () => void;
  onStatus: (action: StatusAction) => void;
}) {
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button
          type="button"
          className="rounded-md p-1.5 text-muted-foreground hover:bg-muted hover:text-foreground"
          aria-label={`Actions for ${employee.name ?? employee.employeeCode}`}
          onClick={(e) => e.stopPropagation()}
        >
          <MoreHorizontal className="h-4 w-4" />
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-48" onClick={(e) => e.stopPropagation()}>
        <DropdownMenuItem onClick={onView}>View profile</DropdownMenuItem>
        {canWrite && (
          <>
            <DropdownMenuItem onClick={onEdit}>Edit details</DropdownMenuItem>
            {employee.hasLogin && <DropdownMenuItem onClick={onReset}>Reset password</DropdownMenuItem>}
            <DropdownMenuSeparator />
            <DropdownMenuLabel className="text-xs text-muted-foreground">Employment</DropdownMenuLabel>
            {employee.employmentStatus !== "ACTIVE" && employee.employmentStatus !== "EXITED" && (
              <DropdownMenuItem onClick={() => onStatus("activate")}>Activate</DropdownMenuItem>
            )}
            {employee.employmentStatus !== "EXITED" && (
              <>
                <DropdownMenuItem onClick={() => onStatus("deactivate")}>Deactivate login</DropdownMenuItem>
                <DropdownMenuItem onClick={() => onStatus("exit")} className="text-danger focus:text-danger">
                  Record exit
                </DropdownMenuItem>
              </>
            )}
            {employee.employmentStatus === "EXITED" && (
              <DropdownMenuItem onClick={() => onStatus("reinstate")}>Reinstate</DropdownMenuItem>
            )}
          </>
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
