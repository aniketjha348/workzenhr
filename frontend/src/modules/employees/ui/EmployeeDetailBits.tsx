"use client";

// Employee detail — small shared pieces (meta chip, definition rows,
// salary structure rows, status menu). Split from EmployeeDetailPage.tsx.
import { Button } from "@/components/ui/button";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuLabel, DropdownMenuSeparator, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { inr } from "@/shared/utils/format";
import type { StatusAction } from "./EmployeeStatusDialog";

export function MetaChip({ children }: { children: React.ReactNode }) {
  return (
    <span className="inline-flex items-center rounded-full border bg-muted/40 px-2.5 py-0.5 text-xs text-muted-foreground">
      {children}
    </span>
  );
}

export function DefRow({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-4 border-b py-2.5 text-sm last:border-0">
      <dt className="shrink-0 text-muted-foreground">{label}</dt>
      <dd className="min-w-0 truncate text-right font-medium">{children}</dd>
    </div>
  );
}

export function StructureRow({ label, value }: { label: string; value: number }) {
  return (
    <tr className="border-b last:border-0">
      <td className="px-3 py-2 text-muted-foreground">{label}</td>
      <td className="px-3 py-2 text-right tabular-nums">{inr(value)}</td>
    </tr>
  );
}

export function StatusMenu({ employmentStatus, onAction }: { employmentStatus: string; onAction: (a: StatusAction) => void }) {
  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button variant="outline">Status</Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-48">
        <DropdownMenuLabel className="text-xs text-muted-foreground">Employment actions</DropdownMenuLabel>
        <DropdownMenuSeparator />
        {employmentStatus !== "ACTIVE" && employmentStatus !== "EXITED" && (
          <DropdownMenuItem onClick={() => onAction("activate")}>Activate</DropdownMenuItem>
        )}
        {employmentStatus !== "EXITED" && (
          <>
            <DropdownMenuItem onClick={() => onAction("deactivate")}>Deactivate login</DropdownMenuItem>
            <DropdownMenuItem onClick={() => onAction("exit")} className="text-danger focus:text-danger dark:text-danger">
              Record exit
            </DropdownMenuItem>
          </>
        )}
        {employmentStatus === "EXITED" && (
          <DropdownMenuItem onClick={() => onAction("reinstate")}>Reinstate</DropdownMenuItem>
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
