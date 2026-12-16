"use client";

// WorkZen HR — employee picker options for the lifecycle dialogs. Split
// from lifecycle-bits.tsx (Wave 10, plan §6).
import { useEmployeeOptions as useEmployeeOptionsQuery } from "@/modules/employees/ui/use-employee-options";

/**
 * Employee picker options for the lifecycle dialogs. "onboarding" accepts
 * anyone who has not exited (the API rejects tasks for EXITED employees);
 * "exit" accepts ACTIVE and PROBATION employees (NOTICE_PERIOD already have
 * an active exit, which the server rejects with a 409).
 */
export function useEmployeeOptions(variant: "onboarding" | "exit", enabled = true) {
  // Variant filtering stays client-side (the options endpoint accepts one
  // status only); the fetch itself is the shared picker query.
  const base = useEmployeeOptionsQuery({ enabled });
  return { ...base, data: base.data?.filter((e) => variant === "exit" ? e.employmentStatus === "ACTIVE" || e.employmentStatus === "PROBATION" : e.employmentStatus !== "EXITED") };
}
