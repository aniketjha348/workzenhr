"use client";

// WorkZen HR — employee picker options for the lifecycle dialogs. Split
// from lifecycle-bits.tsx (Wave 10, plan §6).
import { useQuery } from "@tanstack/react-query";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";

/**
 * Employee picker options for the lifecycle dialogs. "onboarding" accepts
 * anyone who has not exited (the API rejects tasks for EXITED employees);
 * "exit" accepts ACTIVE and PROBATION employees (NOTICE_PERIOD already have
 * an active exit, which the server rejects with a 409).
 */
export function useEmployeeOptions(variant: "onboarding" | "exit", enabled = true) {
  return useQuery({
    queryKey: ["lifecycle", "employees", "options", variant],
    queryFn: async () => {
      // No `status` param: the variant filter below is client-side (exit =
      // ACTIVE|PROBATION, onboarding = non-EXITED), which a single-status
      // options request cannot express.
      const data = await api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200");
      return data.rows.filter((e) =>
        variant === "exit"
          ? e.employmentStatus === "ACTIVE" || e.employmentStatus === "PROBATION"
          : e.employmentStatus !== "EXITED"
      );
    },
    enabled,
    staleTime: 5 * 60_000,
  });
}
