"use client";

// Payroll — TDS Certificates tab (payroll:read_all to list, payroll:process
// to import/authenticate/publish). The legally valid certificate is the
// TRACES-generated Form 16 (≤FY2025-26) / Form 130 (TY2026-27+) PDF, issued
// after the quarterly statement (24Q/138) is processed. This tab tracks that
// official file: import → authenticate (manual or digital signature with
// control number) → publish to the employee portal. The Form16PartB preview
// in Tax profiles is supporting computation only, never the certificate.

import { useEffect, useMemo, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Download, FileCheck2 } from "lucide-react";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type { TaxCertificateDTO } from "@/modules/payroll/types";
import { certificateForFinancialYear } from "@/modules/payroll/calculators/tax-certificate";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Skeleton } from "@/components/ui/skeleton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { TaxCertificateImportForm } from "./TaxCertificateImportForm";
import { normalizeFbpList } from "./fbp-helpers";
const CERTS_KEY = ["payroll", "tax-certificates"] as const;

function errText(err: unknown): string {
  return err instanceof ApiClientError ? err.message : "Something went wrong. Please retry.";
}

export function TaxCertificatesTab() {
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const qc = useQueryClient();

  const [fyFilter, setFyFilter] = useState("");
  const [employeeId, setEmployeeId] = useState("");
  const [financialYear, setFinancialYear] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [isDuplicate, setIsDuplicate] = useState(false);
  const [annexureByUs, setAnnexureByUs] = useState(true);
  const [supersedesId, setSupersedesId] = useState<string>("");
  const [employeeSearchInput, setEmployeeSearchInput] = useState("");
  const [employeeSearch, setEmployeeSearch] = useState("");
  const [authFor, setAuthFor] = useState<string | null>(null);
  const [authMethod, setAuthMethod] = useState<"MANUAL" | "DIGITAL">("MANUAL");
  const [signatoryName, setSignatoryName] = useState("");
  const [controlNumber, setControlNumber] = useState("");

  const listQ = useQuery({
    queryKey: [...CERTS_KEY, fyFilter],
    // Backend returns ApiResponse<List<...>> — unwrapped to a bare array.
    queryFn: async () =>
      normalizeFbpList<TaxCertificateDTO>(
        await api.get<unknown>(
          `/api/v1/tenant/payroll/tax-certificates${fyFilter ? `?financialYear=${encodeURIComponent(fyFilter)}` : ""}`
        ),
      ),
  });
  const rows = useMemo(() => listQ.data ?? [], [listQ.data]);

  // Debounced (~300ms) employee search for the picker below; the settled
  // value drives the options query (server `search` matches name/code).
  useEffect(() => {
    const t = window.setTimeout(() => setEmployeeSearch(employeeSearchInput.trim()), 300);
    return () => window.clearTimeout(t);
  }, [employeeSearchInput]);

  const { data: employeeOptions, isError: optionsIsError, error: optionsError, refetch: refetchOptions } = useQuery({
    queryKey: ["employee-options", "certificates", employeeSearch],
    queryFn: () =>
      api.get<{ rows: EmployeeOptionDTO[] }>(
        `/api/v1/tenant/employees/options?limit=200${employeeSearch ? `&search=${encodeURIComponent(employeeSearch)}` : ""}`
      ),
    placeholderData: keepPreviousData,
  });

  const naming = certificateForFinancialYear(financialYear);
  const supersedeCandidates = useMemo(
    () => rows.filter((r) => r.employeeId === employeeId && r.financialYear === financialYear && r.status !== "SUPERSEDED"),
    [rows, employeeId, financialYear]
  );

  const invalidate = () => qc.invalidateQueries({ queryKey: CERTS_KEY });

  const importMut = useMutation({
    mutationFn: async () => {
      if (!file) throw new Error("Choose the official PDF downloaded from TRACES.");
      const form = new FormData();
      form.append("file", file);
      form.append("employeeId", employeeId);
      form.append("financialYear", financialYear);
      if (isDuplicate) form.append("isDuplicate", "true");
      form.append("annexureIByThisEmployer", annexureByUs ? "true" : "false");
      if (supersedesId) form.append("supersedesId", supersedesId);
      return api.postForm<{ certificate: TaxCertificateDTO }>("/api/v1/tenant/payroll/tax-certificates", form);
    },
    onSuccess: () => {
      toast.success("Certificate imported. Authenticate it, then publish to the employee portal.");
      setFile(null);
      setSupersedesId("");
      void invalidate();
    },
    onError: (e) => toast.error(errText(e)),
  });

  const actionMut = useMutation({
    mutationFn: async (args: { id: string; action: "authenticate" | "publish" | "withdraw" }) => {
      if (args.action === "authenticate") {
        return api.post(`/api/v1/tenant/payroll/tax-certificates/${args.id}/authenticate`, {
          authenticationMethod: authMethod,
          signatoryName,
          controlNumber: authMethod === "DIGITAL" ? controlNumber : undefined,
        });
      }
      return api.post(`/api/v1/tenant/payroll/tax-certificates/${args.id}/${args.action}`, {});
    },
    onSuccess: (_data, args) => {
      toast.success(
        args.action === "authenticate" ? "Certificate authenticated." : args.action === "publish" ? "Published to the employee portal." : "Withdrawn from the employee portal."
      );
      setAuthFor(null);
      setSignatoryName("");
      setControlNumber("");
      void invalidate();
    },
    onError: (e) => toast.error(errText(e)),
  });

  const busy = importMut.isPending || actionMut.isPending;

  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">
        The valid certificate is generated on TRACES after Form 24Q/138 is filed and processed — download the
        official PDF there, then import, authenticate (manual or digital signature) and publish it here. The
        computation preview in Tax profiles is supporting workings only, not the certificate.
      </p>

      {canProcess && (
        <TaxCertificateImportForm
          employeeSearchInput={employeeSearchInput}
          setEmployeeSearchInput={setEmployeeSearchInput}
          employeeId={employeeId}
          setEmployeeId={setEmployeeId}
          employeeOptions={employeeOptions}
          optionsIsError={optionsIsError}
          optionsError={optionsError}
          refetchOptions={refetchOptions}
          financialYear={financialYear}
          setFinancialYear={setFinancialYear}
          file={file}
          setFile={setFile}
          supersedeCandidates={supersedeCandidates}
          supersedesId={supersedesId}
          setSupersedesId={setSupersedesId}
          isDuplicate={isDuplicate}
          setIsDuplicate={setIsDuplicate}
          annexureByUs={annexureByUs}
          setAnnexureByUs={setAnnexureByUs}
          busy={busy}
          naming={naming}
          onImport={() => importMut.mutate()}
        />
      )}

      <div className="flex flex-wrap items-center gap-2">
        <Input
          className="w-32"
          placeholder="Filter FY 2026-27"
          aria-label="Filter by financial year"
          value={fyFilter}
          onChange={(e) => setFyFilter(e.target.value.trim())}
        />
      </div>

      {listQ.isLoading ? (
        <Skeleton className="h-24 w-full" />
      ) : listQ.isError ? (
        <InlineErrorMessage message={errText(listQ.error)} onRetry={() => void listQ.refetch()} />
      ) : rows.length === 0 ? (
        <EmptyState
          title="No certificates imported yet"
          description="Download the official PDF from TRACES and import it above."
        />
      ) : (
        <div className="overflow-x-auto rounded-lg border">
          <table className="w-full text-sm">
            <thead>
              <tr className="border-b bg-muted/40 text-left text-xs text-muted-foreground">
                <th className="px-3 py-2 font-medium">Employee</th>
                <th className="px-3 py-2 font-medium">Certificate</th>
                <th className="px-3 py-2 font-medium">Authentication</th>
                <th className="px-3 py-2 font-medium">Status</th>
                <th className="px-3 py-2 font-medium">Actions</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((c) => (
                <tr key={c.id} className="border-b last:border-0">
                  <td className="px-3 py-2">
                    <div className="font-medium">{c.employeeName ?? "—"}</div>
                    <div className="text-xs text-muted-foreground">{c.employeeCode}</div>
                  </td>
                  <td className="px-3 py-2">
                    <div>
                      {certificateForFinancialYear(c.financialYear)?.formLabel ?? c.formLabel ?? "Form 16"} · FY {c.financialYear}
                      {c.isDuplicate ? " · duplicate" : ""}
                    </div>
                    <div className="text-xs text-muted-foreground">{c.fileName}</div>
                  </td>
                  <td className="px-3 py-2 text-xs">
                    {c.authenticationMethod
                      ? `${c.authenticationMethod === "DIGITAL" ? "Digital" : "Manual"} · ${c.signatoryName ?? "—"}${c.controlNumber ? ` · #${c.controlNumber}` : ""}`
                      : "Not authenticated"}
                  </td>
                  <td className="px-3 py-2">
                    <StatusBadge value={c.status} />
                  </td>
                  <td className="px-3 py-2">
                    <div className="flex flex-wrap gap-1.5">
                      {canProcess && c.status === "IMPORTED" && (
                        <Button size="sm" variant="outline" disabled={busy} onClick={() => setAuthFor(authFor === c.id ? null : c.id)}>
                          <FileCheck2 className="mr-1.5 h-3.5 w-3.5" /> Authenticate
                        </Button>
                      )}
                      {canProcess && c.status === "AUTHENTICATED" && (
                        <Button size="sm" disabled={busy} onClick={() => actionMut.mutate({ id: c.id, action: "publish" })}>
                          Publish
                        </Button>
                      )}
                      {canProcess && c.status === "PUBLISHED" && (
                        <Button size="sm" variant="outline" disabled={busy} onClick={() => actionMut.mutate({ id: c.id, action: "withdraw" })}>
                          Withdraw
                        </Button>
                      )}
                      <Button
                        size="sm"
                        variant="outline"
                        onClick={() => void api.download(`/api/v1/tenant/payroll/tax-certificates/${c.id}/download`, c.fileName).catch((e) => toast.error(errText(e)))}
                      >
                        <Download className="mr-1.5 h-3.5 w-3.5" /> PDF
                      </Button>
                    </div>
                    {authFor === c.id && (
                      <form
                        className="mt-2 flex flex-wrap items-end gap-2 rounded-md border p-2"
                        onSubmit={(e) => {
                          e.preventDefault();
                          actionMut.mutate({ id: c.id, action: "authenticate" });
                        }}
                      >
                        <Select value={authMethod} onValueChange={(v) => setAuthMethod(v as "MANUAL" | "DIGITAL")}>
                          <SelectTrigger className="w-36" aria-label="Authentication method">
                            <SelectValue />
                          </SelectTrigger>
                          <SelectContent>
                            <SelectItem value="MANUAL">Manual signature</SelectItem>
                            <SelectItem value="DIGITAL">Digital signature</SelectItem>
                          </SelectContent>
                        </Select>
                        <Input className="w-44" placeholder="Authorised signatory name" value={signatoryName} onChange={(e) => setSignatoryName(e.target.value)} required />
                        {authMethod === "DIGITAL" && (
                          <Input className="w-40" placeholder="Control number" value={controlNumber} onChange={(e) => setControlNumber(e.target.value)} required />
                        )}
                        <Button type="submit" size="sm" disabled={busy}>
                          Confirm authentication
                        </Button>
                      </form>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
