import { createElement, type ReactNode } from "react";
import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { act, renderHook, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import { ApiClientError, api } from "@/shared/middleware/client-api.client";
import { employeeKeys } from "@/modules/employees/services/employee-keys";
import * as empApi from "@/modules/employees/services/employee-api";
import * as essApi from "@/modules/employees/services/employee-ess-api";
import {
  useChangeEmployeeStatus,
  useEmployeesList,
  useSaveEmployee,
} from "@/modules/employees/services/employee-queries";
import {
  useEssFbpAllocations,
  useSaveEssFbpAllocation,
  useSubmitEssLeaveRequest,
} from "@/modules/employees/services/employee-ess-queries";

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
});

function spyOnMethod<K extends "get" | "post" | "patch" | "put" | "del" | "postForm" | "download">(
  method: K,
  impl: (...args: never[]) => unknown
) {
  const spy = spyOn(api, method).mockImplementation(impl as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function makeWrapper(qc: QueryClient) {
  return function Wrapper({ children }: { children: ReactNode }) {
    return createElement(QueryClientProvider, { client: qc }, children);
  };
}

const LIST_FILTERS = {
  search: "",
  departmentId: "ALL",
  status: "ALL",
  employmentType: "ALL",
  sort: "name",
  direction: "asc",
  page: 1,
};

describe("employees query-key factory", () => {
  test("directory, detail and profile keys keep their pre-extraction literals", () => {
    expect(employeeKeys.employeesRoot()).toEqual(["tenant", "employees"]);
    expect(employeeKeys.employeesList(LIST_FILTERS)).toEqual(["tenant", "employees", LIST_FILTERS]);
    expect(employeeKeys.employeeRoot()).toEqual(["tenant", "employee"]);
    expect(employeeKeys.employee("e1")).toEqual(["tenant", "employee", "e1"]);
    expect(employeeKeys.employeeHistory("e1")).toEqual(["tenant", "employee", "e1", "history"]);
    expect(employeeKeys.profileSection("e1", "education")).toEqual([
      "tenant", "employee", "e1", "education",
    ]);
    expect(employeeKeys.customFieldValues("e1")).toEqual([
      "tenant", "employee", "e1", "custom-fields",
    ]);
    expect(employeeKeys.customFieldDefs()).toEqual([
      "tenant", "employees", "custom-fields", "defs",
    ]);
  });

  test("organization and shared tenant keys match their owners", () => {
    expect(employeeKeys.organization()).toEqual(["tenant", "organization"]);
    expect(employeeKeys.organizationTree()).toEqual([
      "tenant", "organization", "departments", "tree",
    ]);
    expect(employeeKeys.orgChart()).toEqual(["tenant", "org-chart"]);
    expect(employeeKeys.overview()).toEqual(["tenant", "overview"]);
    expect(employeeKeys.onboarding()).toEqual(["tenant", "onboarding"]);
    expect(employeeKeys.documents()).toEqual(["tenant", "documents"]);
    expect(employeeKeys.ess()).toEqual(["tenant", "ess"]);
  });

  test("ESS keys are rooted so root invalidations match year-specific queries", () => {
    expect(employeeKeys.essFbpAllocations("2026-2027")).toEqual([
      "ess", "fbp-allocations", "2026-2027",
    ]);
    expect(employeeKeys.essFbpProofs("2026-2027")).toEqual([
      "ess", "fbp-proofs", "2026-2027",
    ]);
    expect(employeeKeys.essFbpCatalog()).toEqual(["ess", "fbp-catalog"]);
    expect(employeeKeys.essTaxDeclarations("2026-2027")).toEqual([
      "ess", "tax-declarations", "2026-2027",
    ]);
    expect(employeeKeys.essTaxProofs("2026-2027")).toEqual(["ess", "tax-proofs", "2026-2027"]);
    expect(employeeKeys.essTaxCertificates()).toEqual(["ess", "tax-certificates"]);
  });
});

describe("employees endpoint URL + body contracts", () => {
  test("list URL drops ALL filters and forwards the abort signal", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({ rows: [], total: 0 }));
    const signal = new AbortController().signal;
    await empApi.fetchEmployees(LIST_FILTERS, signal);
    expect(get.mock.calls[0]).toEqual([
      "/api/v1/tenant/employees?page=1&pageSize=15&sort=name&direction=asc",
      signal,
    ]);

    await empApi.fetchEmployees(
      { ...LIST_FILTERS, search: "ana", departmentId: "d1", status: "ACTIVE", employmentType: "FULL_TIME", page: 2 },
      signal
    );
    expect(get.mock.calls[1][0]).toBe(
      "/api/v1/tenant/employees?page=2&pageSize=15&sort=name&direction=asc&search=ana&departmentId=d1&status=ACTIVE&employmentType=FULL_TIME"
    );
  });

  test("create posts and edit patches; status only sends exitDate on exit", async () => {
    const post = spyOnMethod("post", () => Promise.resolve({ employee: { id: "e1" } }));
    const patch = spyOnMethod("patch", () => Promise.resolve({ employee: { id: "e1" } }));
    await empApi.createEmployee({ firstName: "A" });
    expect(post.mock.calls[0]).toEqual(["/api/v1/tenant/employees", { firstName: "A" }]);
    await empApi.updateEmployee("e1", { firstName: "B" });
    expect(patch.mock.calls[0]).toEqual(["/api/v1/tenant/employees/e1", { firstName: "B" }]);

    await empApi.changeEmployeeStatus("e1", "deactivate");
    expect(post.mock.calls[1]).toEqual([
      "/api/v1/tenant/employees/e1/status",
      { action: "deactivate" },
    ]);
    await empApi.changeEmployeeStatus("e1", "exit", "2026-12-31");
    expect(post.mock.calls[2]).toEqual([
      "/api/v1/tenant/employees/e1/status",
      { action: "exit", exitDate: "2026-12-31" },
    ]);
  });

  test("rehire unwraps both envelope shapes and tolerates a bare response", async () => {
    const post = spyOnMethod("post", () => Promise.resolve({ employee: { id: "e2" } }));
    expect(await empApi.rehireEmployee("e1", { joiningDate: "2026-12-01" })).toEqual({ id: "e2" } as never);
    post.mockImplementation(() => Promise.resolve({ data: { employee: { id: "e3" } } }) as never);
    expect(await empApi.rehireEmployee("e1", { joiningDate: "2026-12-01" })).toEqual({ id: "e3" } as never);
    post.mockImplementation(() => Promise.resolve({}) as never);
    expect(await empApi.rehireEmployee("e1", { joiningDate: "2026-12-01" })).toBeNull();
  });

  test("profile section create posts, edit patches and delete targets the entry", async () => {
    const post = spyOnMethod("post", () => Promise.resolve({}));
    const patch = spyOnMethod("patch", () => Promise.resolve({}));
    const del = spyOnMethod("del", () => Promise.resolve({}));
    await empApi.saveProfileSectionEntry("e1", "education", undefined, { degree: "BSc" });
    expect(post.mock.calls[0]).toEqual([
      "/api/v1/tenant/employees/e1/education",
      { degree: "BSc" },
    ]);
    await empApi.saveProfileSectionEntry("e1", "education", "ed1", { degree: "MSc" });
    expect(patch.mock.calls[0]).toEqual([
      "/api/v1/tenant/employees/e1/education/ed1",
      { degree: "MSc" },
    ]);
    await empApi.deleteProfileSectionEntry("e1", "skills", "sk1");
    expect(del.mock.calls[0][0]).toBe("/api/v1/tenant/employees/e1/skills/sk1");
  });

  test("custom field values PUT wraps values; defs branch on create vs edit", async () => {
    const put = spyOnMethod("put", () => Promise.resolve([]));
    const post = spyOnMethod("post", () => Promise.resolve({}));
    const patch = spyOnMethod("patch", () => Promise.resolve({}));
    await empApi.saveCustomFieldValues("e1", { tshirt: "M" });
    expect(put.mock.calls[0]).toEqual([
      "/api/v1/tenant/employees/e1/custom-fields",
      { values: { tshirt: "M" } },
    ]);
    await empApi.saveCustomFieldDef(null, { label: "T-shirt" });
    expect(post.mock.calls[0]).toEqual([
      "/api/v1/tenant/employees/custom-fields/defs",
      { label: "T-shirt" },
    ]);
    await empApi.saveCustomFieldDef("cf1", { label: "T-shirt" });
    expect(patch.mock.calls[0]).toEqual([
      "/api/v1/tenant/employees/custom-fields/defs/cf1",
      { label: "T-shirt" },
    ]);
  });

  test("organization entities choose POST on create and PATCH on edit", async () => {
    const post = spyOnMethod("post", () => Promise.resolve({}));
    const patch = spyOnMethod("patch", () => Promise.resolve({}));
    const del = spyOnMethod("del", () => Promise.resolve({}));
    await empApi.saveOrgEntity("departments", null, { name: "Engineering" });
    expect(post.mock.calls[0]).toEqual([
      "/api/v1/tenant/organization/departments",
      { name: "Engineering" },
    ]);
    await empApi.saveOrgEntity("departments", "d1", { name: "Platform" });
    expect(patch.mock.calls[0]).toEqual([
      "/api/v1/tenant/organization/departments/d1",
      { name: "Platform" },
    ]);
    await empApi.deleteOrgEntity("teams", "t1");
    expect(del.mock.calls[0][0]).toBe("/api/v1/tenant/organization/teams/t1");
  });
});

describe("ESS endpoint contracts", () => {
  test("FBP allocation read encodes the financial year and unwraps {rows}", async () => {
    spyOnMethod("get", () => Promise.resolve({ rows: [{ componentId: "c1" }] }));
    const rows = await essApi.fetchEssFbpAllocations("2026-27");
    expect(api.get).toHaveBeenCalledWith(
      "/api/v1/tenant/payroll/fbp-allocations/me?financialYear=2026-27"
    );
    expect(rows).toEqual([{ componentId: "c1" }] as never);
  });

  test("tax declarations scope the profile read to the signed-in employee", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({ rows: [] }));
    const signal = new AbortController().signal;
    await essApi.fetchEssTaxDeclarations("2026-2027", signal);
    expect(get.mock.calls[0]).toEqual([
      "/api/v1/tenant/payroll/tax-profiles?financialYear=2026-2027&scope=mine",
      signal,
    ]);
  });

  test("punch, leave and FBP writes hit their session-scoped paths", async () => {
    const post = spyOnMethod("post", () => Promise.resolve({}));
    await essApi.essPunch("check-out");
    expect(post.mock.calls[0][0]).toBe("/api/v1/tenant/attendance/check-out");
    await essApi.submitEssLeaveRequest({
      leaveTypeId: "lt1", startDate: "2026-12-20", endDate: "2026-12-21", reason: "Family",
    });
    expect(post.mock.calls[1][0]).toBe("/api/v1/tenant/leave/requests");
    await essApi.saveEssFbpAllocation({
      planId: "p1", componentId: "c1", monthlyAmount: 1000, financialYear: "2026-2027",
    });
    expect(post.mock.calls[2]).toEqual([
      "/api/v1/tenant/payroll/fbp-allocations/me",
      { planId: "p1", componentId: "c1", monthlyAmount: 1000, financialYear: "2026-2027" },
    ]);
  });

  test("tax certificate download mirrors the employee document download", async () => {
    const download = spyOnMethod("download", () => Promise.resolve(undefined));
    await essApi.downloadEssTaxCertificate("tc1", "form16.pdf");
    expect(download.mock.calls[0]).toEqual([
      "/api/v1/tenant/payroll/tax-certificates/tc1/download",
      "form16.pdf",
    ]);
  });
});

describe("employees hooks", () => {
  test("useEmployeesList caches under the filter key and forwards filters", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({ rows: [], total: 0 }));
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const filters = { ...LIST_FILTERS, search: "ana", page: 2 };
    const { result } = renderHook(() => useEmployeesList(filters), { wrapper: makeWrapper(qc) });
    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(qc.getQueryData(employeeKeys.employeesList(filters))).toEqual({ rows: [], total: 0 });
    expect(String(get.mock.calls[0][0])).toContain("search=ana");
  });

  test("useSaveEmployee posts a create and invalidates the directory + org caches", async () => {
    const post = spyOnMethod("post", () => Promise.resolve({ employee: { id: "e1", employeeCode: "E001" } }));
    const qc = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
    const invalidate = spyOn(qc, "invalidateQueries");
    const savedIds: string[] = [];
    const { result } = renderHook(
      () => useSaveEmployee({ onSuccess: (saved) => savedIds.push(saved.id) }),
      { wrapper: makeWrapper(qc) }
    );
    await act(async () => {
      await result.current.mutateAsync({ id: null, payload: { firstName: "Ana" } });
    });
    expect(post).toHaveBeenCalledWith("/api/v1/tenant/employees", { firstName: "Ana" });
    expect(savedIds).toEqual(["e1"]);
    for (const key of [
      employeeKeys.employeesRoot(),
      employeeKeys.employeeRoot(),
      employeeKeys.organization(),
      employeeKeys.orgChart(),
      employeeKeys.overview(),
    ]) {
      expect(invalidate).toHaveBeenCalledWith({ queryKey: key });
    }
  });

  test("useChangeEmployeeStatus includes the exit date only for exit", async () => {
    const post = spyOnMethod("post", () => Promise.resolve({ employee: { id: "e1", name: "Ana" } }));
    const qc = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
    const { result } = renderHook(() => useChangeEmployeeStatus("Exit"), {
      wrapper: makeWrapper(qc),
    });
    await act(async () => {
      await result.current.mutateAsync({ id: "e1", action: "exit", exitDate: "2026-12-31" });
    });
    expect(post.mock.calls[0]).toEqual([
      "/api/v1/tenant/employees/e1/status",
      { action: "exit", exitDate: "2026-12-31" },
    ]);
  });

  test("useEssFbpAllocations shares the ess allocation key", async () => {
    spyOnMethod("get", () => Promise.resolve([{ componentId: "c1" }]));
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const { result } = renderHook(() => useEssFbpAllocations("2026-2027"), {
      wrapper: makeWrapper(qc),
    });
    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(qc.getQueryData(employeeKeys.essFbpAllocations("2026-2027"))).toEqual([
      { componentId: "c1" },
    ]);
  });

  test("useSaveEssFbpAllocation invalidates the allocation root", async () => {
    const post = spyOnMethod("post", () => Promise.resolve({}));
    const qc = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
    const invalidate = spyOn(qc, "invalidateQueries");
    const { result } = renderHook(() => useSaveEssFbpAllocation(), { wrapper: makeWrapper(qc) });
    await act(async () => {
      await result.current.mutateAsync({
        planId: "p1", componentId: "c1", monthlyAmount: 500, financialYear: "2026-2027",
      });
    });
    expect(post).toHaveBeenCalledWith("/api/v1/tenant/payroll/fbp-allocations/me", {
      planId: "p1", componentId: "c1", monthlyAmount: 500, financialYear: "2026-2027",
    });
    expect(invalidate).toHaveBeenCalledWith({ queryKey: employeeKeys.essFbpAllocationsRoot() });
  });

  test("useSubmitEssLeaveRequest turns OVERLAP into friendlier copy for the dialog", async () => {
    spyOnMethod("post", () => Promise.reject(new ApiClientError(409, "OVERLAP", "Leave dates overlap")));
    const qc = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
    const messages: string[] = [];
    const { result } = renderHook(
      () => useSubmitEssLeaveRequest({ onError: (msg) => messages.push(msg) }),
      { wrapper: makeWrapper(qc) }
    );
    await act(async () => {
      await result.current
        .mutateAsync({
          leaveTypeId: "lt1", startDate: "2026-12-20", endDate: "2026-12-21", reason: "x",
        })
        .catch(() => {});
    });
    expect(messages[0]).toBe(
      "You already have a pending or approved leave request overlapping these dates."
    );
  });
});
