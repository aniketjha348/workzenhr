// Employee detail — shared DTOs for the detail page and its tab/dialog
// pieces. Split from EmployeeDetailPage.tsx (behavior-preserving).
import type { EmployeeDTO } from "@/modules/employees/types";
import type { DocumentDTO } from "@/modules/documents/types";
import type { LeaveBalanceDTO } from "@/modules/leave/types";
import type { SalaryStructureDTO } from "@/modules/payroll/types";

export interface EmployeeEventDTO {
  id: string;
  type: string;
  detail: string;
  actorEmail: string;
  createdAt: string;
}

export interface EmployeeDetailDTO {
  employee: EmployeeDTO;
  department: { id: string; name: string } | null;
  designation: { id: string; title: string } | null;
  manager: { id: string; name: string; code: string } | null;
  salaryStructures: SalaryStructureDTO[];
  events: EmployeeEventDTO[];
  documents: DocumentDTO[];
  balances: LeaveBalanceDTO[];
}
