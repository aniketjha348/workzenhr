"use client";

// Employees directory — search input and department/status/type filters.
// Split from EmployeesPage.tsx (behavior-preserving).
import { Search } from "lucide-react";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import type { DepartmentDTO } from "@/modules/employees/types";

const STATUS_OPTIONS = [
  { value: "PROBATION", label: "Probation" },
  { value: "ACTIVE", label: "Active" },
  { value: "NOTICE_PERIOD", label: "Notice period" },
  { value: "EXITED", label: "Exited" },
];

const TYPE_OPTIONS = [
  { value: "FULL_TIME", label: "Full time" },
  { value: "PART_TIME", label: "Part time" },
  { value: "CONTRACT", label: "Contract" },
  { value: "INTERN", label: "Intern" },
];

export function EmployeesToolbar({
  searchInput, onSearchChange, canReadOrg, departmentId, status,
  employmentType, departments, onFilterChange,
}: {
  searchInput: string;
  onSearchChange: (value: string) => void;
  canReadOrg: boolean;
  departmentId: string;
  status: string;
  employmentType: string;
  departments: DepartmentDTO[];
  onFilterChange: (patch: Record<string, string | undefined>, opts?: { replace?: boolean }) => void;
}) {
  return (
    <div className="grid gap-2 rounded-lg border border-border bg-card p-2.5 shadow-xs sm:grid-cols-2 lg:grid-cols-4">
      <div className="space-y-1">
        <Label htmlFor="emp-search" className="text-[10px] font-medium uppercase tracking-wider text-muted-foreground">Search employees</Label>
        <div className="relative">
          <Search
            className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-muted-foreground"
            aria-hidden="true"
          />
          <Input
            id="emp-search"
            value={searchInput}
            onChange={(e) => onSearchChange(e.target.value)}
            placeholder="Search name, email or code…"
            className="h-8 bg-muted/40 pl-8"
          />
        </div>
      </div>
      {canReadOrg && (
        <FilterSelect
          label="Department"
          value={departmentId}
          onChange={(v) => onFilterChange({ departmentId: v === "ALL" ? undefined : v, page: undefined })}
          options={departments.map((d) => ({ value: d.id, label: d.name }))}
          placeholder="All departments"
        />
      )}
      <FilterSelect
        label="Status"
        value={status}
        onChange={(v) => onFilterChange({ status: v === "ALL" ? undefined : v, page: undefined })}
        options={STATUS_OPTIONS}
        placeholder="All statuses"
      />
      <FilterSelect
        label="Type"
        value={employmentType}
        onChange={(v) => onFilterChange({ employmentType: v === "ALL" ? undefined : v, page: undefined })}
        options={TYPE_OPTIONS}
        placeholder="All types"
      />
    </div>
  );
}
