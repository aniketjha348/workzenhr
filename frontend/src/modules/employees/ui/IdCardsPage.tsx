"use client";

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Ban, IdCard, Plus, Printer, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { fmtDate } from "@/shared/utils/format";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { useEmployeesList } from "@/modules/employees/services/employee-queries";
import { PageHeader } from "@/components/shared/PageHeader";
import { EmptyState } from "@/components/shared/EmptyState";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";

interface IdCardTemplate {
  id: string;
  name: string;
  subtitle: string | null;
  accentColor: string;
  validityMonths: number;
  isDefault: boolean;
}

interface IdCardIssuance {
  id: string;
  employeeId: string;
  employeeCode: string;
  employeeName: string;
  departmentName: string | null;
  designationTitle: string | null;
  phone: string | null;
  avatarUrl: string | null;
  templateName: string;
  accentColor: string;
  subtitle: string | null;
  cardNumber: string;
  barcodeValue: string;
  status: string;
  issuedAt: string | null;
  expiresAt: string | null;
}

/** Deterministic compact SVG barcode built from the issuance barcodeValue. */
function MiniBarcode({ value }: { value: string }) {
  const bars = useMemo(() => {
    const out: { x: number; w: number }[] = [];
    let x = 0;
    for (let i = 0; i < value.length; i++) {
      const code = value.charCodeAt(i);
      const w = (code % 3) + 1;
      out.push({ x, w });
      x += w + ((code % 2) + 1);
    }
    return { out, width: Math.max(x, 60) };
  }, [value]);

  return (
    <svg viewBox={`0 0 ${bars.width} 22`} className="h-5 w-full max-w-[160px]" aria-hidden="true">
      {bars.out.map((b, idx) => (
        <rect key={idx} x={b.x} y={0} width={b.w} height={22} fill="currentColor" />
      ))}
    </svg>
  );
}

export default function IdCardsPage() {
  const queryClient = useQueryClient();
  const session = useTenantSession();
  const permissions = usePermissions();
  const canWrite = hasPerm(permissions, "employees:write");

  const [tplName, setTplName] = useState("");
  const [tplSubtitle, setTplSubtitle] = useState("");
  const [tplColor, setTplColor] = useState("#2563EB");
  const [tplValidity, setTplValidity] = useState("24");
  const [employeeId, setEmployeeId] = useState("");
  const [templateId, setTemplateId] = useState("");
  const [previewId, setPreviewId] = useState<string | null>(null);

  const templatesQuery = useQuery({
    queryKey: ["id-cards", "templates"],
    queryFn: ({ signal }) => api.get<IdCardTemplate[]>("/api/v1/tenant/id-cards/templates", signal),
  });
  const issuancesQuery = useQuery({
    queryKey: ["id-cards", "issuances"],
    queryFn: ({ signal }) => api.get<IdCardIssuance[]>("/api/v1/tenant/id-cards/issuances", signal),
  });
  const employeesQuery = useEmployeesList({
    search: "",
    departmentId: "ALL",
    status: "ALL",
    employmentType: "ALL",
    sort: "name",
    direction: "asc",
    page: 1,
  });

  const templates = templatesQuery.data ?? [];
  const issuances = useMemo(() => issuancesQuery.data ?? [], [issuancesQuery.data]);
  const employees = employeesQuery.data?.rows ?? [];

  const activePreview = useMemo(
    () => issuances.find((c) => c.id === previewId) ?? issuances[0] ?? null,
    [issuances, previewId],
  );

  const createTemplate = useMutation({
    mutationFn: () =>
      api.post<IdCardTemplate>("/api/v1/tenant/id-cards/templates", {
        name: tplName.trim(),
        subtitle: tplSubtitle.trim() || null,
        accentColor: tplColor,
        validityMonths: Math.max(1, Number(tplValidity) || 24),
        isDefault: templates.length === 0,
      }),
    onSuccess: () => {
      setTplName("");
      setTplSubtitle("");
      toast.success("ID card template created");
      void queryClient.invalidateQueries({ queryKey: ["id-cards", "templates"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to create template"),
  });

  const deleteTemplate = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/id-cards/templates/${id}`),
    onSuccess: () => {
      toast.success("Template deleted");
      void queryClient.invalidateQueries({ queryKey: ["id-cards", "templates"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to delete template"),
  });

  const issueCard = useMutation({
    mutationFn: () =>
      api.post<IdCardIssuance>("/api/v1/tenant/id-cards/issuances", {
        employeeId,
        templateId: templateId || null,
      }),
    onSuccess: (created) => {
      setEmployeeId("");
      setPreviewId(created.id);
      toast.success(`Issued ID card ${created.cardNumber}`);
      void queryClient.invalidateQueries({ queryKey: ["id-cards", "issuances"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to issue ID card"),
  });

  const revokeCard = useMutation({
    mutationFn: (id: string) => api.post(`/api/v1/tenant/id-cards/issuances/${id}/revoke`),
    onSuccess: () => {
      toast.success("ID card revoked");
      void queryClient.invalidateQueries({ queryKey: ["id-cards", "issuances"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to revoke ID card"),
  });

  return (
    <>
      <PageHeader
        icon={IdCard}
        title="Employee ID Cards"
        description="Design templates, issue digital & printable ID badges, and revoke expired cards."
        actions={
          activePreview ? (
            <Button variant="outline" size="sm" onClick={() => window.print()}>
              <Printer className="mr-1 h-3.5 w-3.5" /> Print / Save PDF
            </Button>
          ) : undefined
        }
      />

      {canWrite && (
        <div className="grid grid-cols-1 gap-3 lg:grid-cols-2">
          <Card>
            <CardHeader>
              <CardTitle as="h2" className="text-xs uppercase tracking-wider text-muted-foreground">New Template</CardTitle>
            </CardHeader>
            <CardContent className="grid grid-cols-1 gap-2 sm:grid-cols-[1fr_1fr_72px_72px_auto] sm:items-end">
              <div className="space-y-1">
                <Label htmlFor="tpl-name" className="text-[11px]">Name</Label>
                <Input id="tpl-name" value={tplName} onChange={(e) => setTplName(e.target.value)} placeholder="Standard Badge" />
              </div>
              <div className="space-y-1">
                <Label htmlFor="tpl-sub" className="text-[11px]">Subtitle</Label>
                <Input id="tpl-sub" value={tplSubtitle} onChange={(e) => setTplSubtitle(e.target.value)} placeholder="HQ Campus" />
              </div>
              <div className="space-y-1">
                <Label htmlFor="tpl-color" className="text-[11px]">Accent</Label>
                <Input id="tpl-color" type="color" value={tplColor} onChange={(e) => setTplColor(e.target.value)} className="h-8 p-0.5" />
              </div>
              <div className="space-y-1">
                <Label htmlFor="tpl-val" className="text-[11px]">Months</Label>
                <Input id="tpl-val" type="number" min={1} max={120} value={tplValidity} onChange={(e) => setTplValidity(e.target.value)} />
              </div>
              <Button size="sm" disabled={!tplName.trim()} loading={createTemplate.isPending} onClick={() => createTemplate.mutate()}>
                <Plus className="mr-1 h-3 w-3" /> Add
              </Button>
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle as="h2" className="text-xs uppercase tracking-wider text-muted-foreground">Issue ID Card</CardTitle>
            </CardHeader>
            <CardContent className="grid grid-cols-1 gap-2 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
              <div className="space-y-1">
                <Label htmlFor="issue-emp" className="text-[11px]">Employee</Label>
                <select
                  id="issue-emp"
                  value={employeeId}
                  onChange={(e) => setEmployeeId(e.target.value)}
                  className="h-8 w-full rounded-lg border border-border bg-card px-2 text-xs text-foreground outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                >
                  <option value="">— Select employee —</option>
                  {employees.map((e) => (
                    <option key={e.id} value={e.id}>
                      {e.name ?? `${e.firstName} ${e.lastName}`} ({e.employeeCode})
                    </option>
                  ))}
                </select>
              </div>
              <div className="space-y-1">
                <Label htmlFor="issue-tpl" className="text-[11px]">Template</Label>
                <select
                  id="issue-tpl"
                  value={templateId}
                  onChange={(e) => setTemplateId(e.target.value)}
                  className="h-8 w-full rounded-lg border border-border bg-card px-2 text-xs text-foreground outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
                >
                  <option value="">Default template</option>
                  {templates.map((t) => (
                    <option key={t.id} value={t.id}>{t.name}</option>
                  ))}
                </select>
              </div>
              <Button size="sm" disabled={!employeeId} loading={issueCard.isPending} onClick={() => issueCard.mutate()}>
                <IdCard className="mr-1 h-3 w-3" /> Issue
              </Button>
            </CardContent>
          </Card>
        </div>
      )}

      <div className="grid grid-cols-1 gap-3 lg:grid-cols-[1fr_290px]">
        <div className="space-y-3">
          <Card>
            <CardHeader>
              <CardTitle as="h2" className="text-xs uppercase tracking-wider text-muted-foreground">
                Issued Cards ({issuances.length})
              </CardTitle>
            </CardHeader>
            <CardContent>
              {issuancesQuery.isLoading ? (
                <div className="space-y-2">{Array.from({ length: 4 }).map((_, i) => <Skeleton key={i} className="h-10 w-full" />)}</div>
              ) : issuances.length === 0 ? (
                <EmptyState icon={IdCard} title="No ID cards issued yet" description="Issue a card above to preview and print." />
              ) : (
                <ul className="divide-y divide-border/60">
                  {issuances.map((card) => (
                    <li
                      key={card.id}
                      onClick={() => setPreviewId(card.id)}
                      className="flex cursor-pointer items-center justify-between gap-2 py-2 text-xs transition-colors hover:bg-muted/40"
                    >
                      <div className="flex min-w-0 items-center gap-2">
                        <UserAvatar name={card.employeeName} src={card.avatarUrl} className="h-7 w-7" />
                        <div className="min-w-0">
                          <p className="truncate font-semibold text-foreground">{card.employeeName}</p>
                          <p className="truncate font-mono text-[10px] text-muted-foreground">
                            {card.cardNumber} · {card.employeeCode}
                          </p>
                        </div>
                      </div>
                      <div className="flex shrink-0 items-center gap-1.5">
                        <Badge variant="outline">{card.templateName}</Badge>
                        <StatusBadge value={card.status} />
                        {canWrite && card.status === "ISSUED" && (
                          <Button
                            variant="ghost"
                            size="sm"
                            onClick={(e) => {
                              e.stopPropagation();
                              revokeCard.mutate(card.id);
                            }}
                            className="h-6 px-1.5 text-[10px] text-danger hover:bg-danger/10"
                          >
                            <Ban className="mr-0.5 h-2.5 w-2.5" /> Revoke
                          </Button>
                        )}
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle as="h2" className="text-xs uppercase tracking-wider text-muted-foreground">
                Templates ({templates.length})
              </CardTitle>
            </CardHeader>
            <CardContent>
              {templates.length === 0 ? (
                <p className="text-xs text-muted-foreground">Using built-in standard template.</p>
              ) : (
                <ul className="divide-y divide-border/60">
                  {templates.map((t) => (
                    <li key={t.id} className="flex items-center justify-between gap-2 py-1.5 text-xs">
                      <div className="flex min-w-0 items-center gap-2">
                        <span className="h-3 w-3 shrink-0 rounded-full border border-border" style={{ backgroundColor: t.accentColor }} />
                        <span className="truncate font-medium">{t.name}</span>
                        {t.subtitle && <span className="truncate text-[10px] text-muted-foreground">· {t.subtitle}</span>}
                      </div>
                      <div className="flex shrink-0 items-center gap-1.5">
                        <Badge variant="outline">{t.validityMonths}m</Badge>
                        {t.isDefault && <Badge variant="success">Default</Badge>}
                        {canWrite && (
                          <Button variant="ghost" size="icon" onClick={() => deleteTemplate.mutate(t.id)} className="h-6 w-6 text-danger hover:bg-danger/10">
                            <Trash2 className="h-3 w-3" />
                          </Button>
                        )}
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </CardContent>
          </Card>
        </div>

        {/* Live Printable Badge Preview */}
        <Card className="h-fit print:border-0 print:shadow-none">
          <CardHeader>
            <CardTitle as="h2" className="text-xs uppercase tracking-wider text-muted-foreground">Live Preview</CardTitle>
          </CardHeader>
          <CardContent className="flex flex-col items-center">
            {activePreview ? (
              <div className="w-full max-w-[240px] overflow-hidden rounded-lg border border-border bg-card shadow-xs">
                <div className="px-3 py-2.5 text-white" style={{ backgroundColor: activePreview.accentColor || "#2563EB" }}>
                  <p className="truncate text-xs font-bold tracking-tight">{session?.tenant.name ?? "WorkZen HR"}</p>
                  <p className="truncate text-[10px] opacity-85">{activePreview.subtitle || "Employee Identity Card"}</p>
                </div>
                <div className="flex flex-col items-center px-3 py-3 text-center">
                  <UserAvatar name={activePreview.employeeName} src={activePreview.avatarUrl} className="h-14 w-14 text-sm ring-2 ring-border" />
                  <p className="mt-2 truncate text-sm font-bold text-foreground">{activePreview.employeeName}</p>
                  <p className="truncate text-[11px] font-medium text-muted-foreground">
                    {activePreview.designationTitle ?? "Employee"}
                  </p>
                  <div className="mt-2 w-full space-y-1 border-t border-border/60 pt-2 text-[10px] text-muted-foreground">
                    <div className="flex justify-between">
                      <span>Code</span>
                      <span className="font-mono font-semibold text-foreground">{activePreview.employeeCode}</span>
                    </div>
                    <div className="flex justify-between">
                      <span>Dept</span>
                      <span className="truncate font-medium text-foreground">{activePreview.departmentName ?? "—"}</span>
                    </div>
                    <div className="flex justify-between">
                      <span>Valid Thru</span>
                      <span className="font-medium text-foreground">{activePreview.expiresAt ? fmtDate(activePreview.expiresAt) : "—"}</span>
                    </div>
                  </div>
                  <div className="mt-2.5 flex w-full flex-col items-center text-foreground">
                    <MiniBarcode value={activePreview.barcodeValue} />
                    <span className="mt-0.5 font-mono text-[9px] text-muted-foreground">{activePreview.barcodeValue}</span>
                  </div>
                </div>
              </div>
            ) : (
              <p className="py-6 text-center text-xs text-muted-foreground">Select or issue a card to preview.</p>
            )}
          </CardContent>
        </Card>
      </div>
    </>
  );
}
