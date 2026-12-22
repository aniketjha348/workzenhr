"use client";

import { useMemo, useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Ban, IdCard, Plus, Printer, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { fmtDate } from "@/shared/utils/format";
import { brandOnLight } from "@/shared/utils/brand-color";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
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
import { cn } from "@/shared/utils/cn";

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

interface EmployeeOption {
  id: string;
  name: string;
  employeeCode: string;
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
    <svg viewBox={`0 0 ${bars.width} 22`} className="h-5 w-full max-w-[168px]" aria-hidden="true">
      {bars.out.map((b, idx) => (
        <rect key={idx} x={b.x} y={0} width={b.w} height={22} fill="currentColor" />
      ))}
    </svg>
  );
}

/** Print-safeCR80 foreground picker (returns dark ink on light accents). */
function safeHeaderInk(hex: string): { bg: string; fg: string } {
  const normalized = brandOnLight(hex || "#2563EB") ?? "#2563EB";
  const m = /^#([0-9a-f]{6})$/i.exec(normalized);
  if (!m) return { bg: "#2563EB", fg: "#FFFFFF" };
  const n = parseInt(m[1], 16);
  const r = ((n >> 16) & 255) / 255;
  const g = ((n >> 8) & 255) / 255;
  const b = (n & 255) / 255;
  const lum = 0.2126 * r + 0.7152 * g + 0.0722 * b;
  return { bg: normalized, fg: lum > 0.52 ? "#0F172A" : "#FFFFFF" };
}

export default function IdCardsPage() {
  const queryClient = useQueryClient();
  const session = useTenantSession();
  const permissions = usePermissions();
  const canWrite = hasPerm(permissions, "employees:write");
  const defaultAccent = session?.tenant.brandColor || "#2563EB";

  const [tplName, setTplName] = useState("");
  const [tplSubtitle, setTplSubtitle] = useState("");
  const [tplColor, setTplColor] = useState(defaultAccent);
  const [tplValidity, setTplValidity] = useState("24");
  const [tplError, setTplError] = useState<string | null>(null);

  const [employeeId, setEmployeeId] = useState("");
  const [templateId, setTemplateId] = useState("");
  const [issueError, setIssueError] = useState<string | null>(null);

  const [previewId, setPreviewId] = useState<string | null>(null);
  const [revokeTarget, setRevokeTarget] = useState<IdCardIssuance | null>(null);
  const [deleteTplTarget, setDeleteTplTarget] = useState<IdCardTemplate | null>(null);

  const templatesQuery = useQuery({
    queryKey: ["id-cards", "templates"],
    queryFn: ({ signal }) => api.get<IdCardTemplate[]>("/api/v1/tenant/id-cards/templates", signal),
  });
  const issuancesQuery = useQuery({
    queryKey: ["id-cards", "issuances"],
    queryFn: ({ signal }) => api.get<IdCardIssuance[]>("/api/v1/tenant/id-cards/issuances", signal),
  });
  const employeeOptionsQuery = useQuery({
    queryKey: ["employees", "options", "id-cards"],
    queryFn: ({ signal }) =>
      api.get<{ rows: EmployeeOption[] }>("/api/v1/tenant/employees/options?limit=500", signal),
    enabled: canWrite,
  });

  const templates = templatesQuery.data ?? [];
  const issuances = useMemo(() => issuancesQuery.data ?? [], [issuancesQuery.data]);
  const employees = employeeOptionsQuery.data?.rows ?? [];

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
        validityMonths: Number(tplValidity),
        isDefault: templates.length === 0,
      }),
    onSuccess: () => {
      setTplName("");
      setTplSubtitle("");
      setTplValidity("24");
      setTplError(null);
      toast.success("ID card template created");
      void queryClient.invalidateQueries({ queryKey: ["id-cards", "templates"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to create template"),
  });

  const deleteTemplate = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/id-cards/templates/${id}`),
    onSuccess: () => {
      setDeleteTplTarget(null);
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
      setIssueError(null);
      setPreviewId(created.id);
      toast.success(`Issued ID card ${created.cardNumber}`);
      void queryClient.invalidateQueries({ queryKey: ["id-cards", "issuances"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to issue ID card"),
  });

  const revokeCard = useMutation({
    mutationFn: (id: string) => api.post(`/api/v1/tenant/id-cards/issuances/${id}/revoke`),
    onSuccess: () => {
      setRevokeTarget(null);
      toast.success("ID card revoked");
      void queryClient.invalidateQueries({ queryKey: ["id-cards", "issuances"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to revoke ID card"),
  });

  const onCreateTemplateSubmit = (e: FormEvent) => {
    e.preventDefault();
    const trimmed = tplName.trim();
    const months = Number(tplValidity);
    if (!trimmed) {
      setTplError("Template name is required.");
      return;
    }
    if (!Number.isInteger(months) || months < 1 || months > 120) {
      setTplError("Validity must be between 1 and 120 months.");
      return;
    }
    setTplError(null);
    createTemplate.mutate();
  };

  const onIssueSubmit = (e: FormEvent) => {
    e.preventDefault();
    if (!employeeId) {
      setIssueError("Please select an employee.");
      return;
    }
    setIssueError(null);
    issueCard.mutate();
  };

  const handlePrint = () => {
    if (!activePreview) return;
    window.print();
  };

  const headerStyle = safeHeaderInk(activePreview?.accentColor || defaultAccent);

  return (
    <>
      <div className="no-print space-y-4">
        <PageHeader
          icon={IdCard}
          title="Employee ID Cards"
          description="Design templates, issue digital & printable ID badges, and revoke expired cards."
          actions={
            activePreview ? (
              <Button variant="outline" size="sm" onClick={handlePrint}>
                <Printer className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Print / Save PDF
              </Button>
            ) : undefined
          }
        />

        {canWrite && (
          <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
            <Card>
              <CardHeader>
                <CardTitle as="h2" className="text-xs uppercase tracking-wider text-muted-foreground">New Template</CardTitle>
              </CardHeader>
              <CardContent>
                <form onSubmit={onCreateTemplateSubmit} noValidate className="space-y-2">
                  <div className="grid grid-cols-1 gap-2 sm:grid-cols-[1fr_1fr_72px_80px_auto] sm:items-end">
                    <div className="space-y-1">
                      <Label htmlFor="tpl-name" className="text-xs">Name</Label>
                      <Input
                        id="tpl-name"
                        value={tplName}
                        maxLength={120}
                        required
                        onChange={(e) => setTplName(e.target.value)}
                        placeholder="Standard Badge"
                      />
                    </div>
                    <div className="space-y-1">
                      <Label htmlFor="tpl-sub" className="text-xs">Subtitle</Label>
                      <Input
                        id="tpl-sub"
                        value={tplSubtitle}
                        maxLength={160}
                        onChange={(e) => setTplSubtitle(e.target.value)}
                        placeholder="HQ Campus"
                      />
                    </div>
                    <div className="space-y-1">
                      <Label htmlFor="tpl-color" className="text-xs">Accent</Label>
                      <Input
                        id="tpl-color"
                        type="color"
                        value={tplColor}
                        onChange={(e) => setTplColor(e.target.value)}
                        className="h-9 p-1"
                      />
                    </div>
                    <div className="space-y-1">
                      <Label htmlFor="tpl-val" className="text-xs">Months</Label>
                      <Input
                        id="tpl-val"
                        type="number"
                        min={1}
                        max={120}
                        value={tplValidity}
                        onChange={(e) => setTplValidity(e.target.value)}
                      />
                    </div>
                    <Button type="submit" size="sm" loading={createTemplate.isPending}>
                      <Plus className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Add
                    </Button>
                  </div>
                  {tplError && <p role="alert" className="text-xs text-danger">{tplError}</p>}
                </form>
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle as="h2" className="text-xs uppercase tracking-wider text-muted-foreground">Issue ID Card</CardTitle>
              </CardHeader>
              <CardContent>
                {employeeOptionsQuery.isError ? (
                  <InlineErrorMessage
                    message="Could not load employees list."
                    error={employeeOptionsQuery.error}
                    onRetry={() => void employeeOptionsQuery.refetch()}
                  />
                ) : (
                  <form onSubmit={onIssueSubmit} noValidate className="space-y-2">
                    <div className="grid grid-cols-1 gap-2 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
                      <div className="space-y-1">
                        <Label htmlFor="issue-emp" className="text-xs">Employee</Label>
                        <select
                          id="issue-emp"
                          value={employeeId}
                          disabled={employeeOptionsQuery.isLoading}
                          onChange={(e) => setEmployeeId(e.target.value)}
                          className="h-9 w-full rounded-lg border border-border bg-card px-2.5 text-compact text-foreground outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-50"
                        >
                          <option value="">
                            {employeeOptionsQuery.isLoading ? "Loading employees…" : "— Select employee —"}
                          </option>
                          {employees.map((e) => (
                            <option key={e.id} value={e.id}>
                              {e.name} ({e.employeeCode})
                            </option>
                          ))}
                        </select>
                      </div>
                      <div className="space-y-1">
                        <Label htmlFor="issue-tpl" className="text-xs">Template</Label>
                        <select
                          id="issue-tpl"
                          value={templateId}
                          disabled={templatesQuery.isLoading}
                          onChange={(e) => setTemplateId(e.target.value)}
                          className="h-9 w-full rounded-lg border border-border bg-card px-2.5 text-compact text-foreground outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50 disabled:opacity-50"
                        >
                          <option value="">Default template</option>
                          {templates.map((t) => (
                            <option key={t.id} value={t.id}>{t.name}</option>
                          ))}
                        </select>
                      </div>
                      <Button type="submit" size="sm" loading={issueCard.isPending}>
                        <IdCard className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Issue
                      </Button>
                    </div>
                    {issueError && <p role="alert" className="text-xs text-danger">{issueError}</p>}
                  </form>
                )}
              </CardContent>
            </Card>
          </div>
        )}
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-[1fr_300px]">
        <div className="no-print space-y-4">
          <Card>
            <CardHeader>
              <CardTitle as="h2" className="text-xs uppercase tracking-wider text-muted-foreground">
                Issued Cards ({issuances.length})
              </CardTitle>
            </CardHeader>
            <CardContent>
              {issuancesQuery.isLoading ? (
                <div className="space-y-2">{Array.from({ length: 4 }).map((_, i) => <Skeleton key={i} className="h-11 w-full" />)}</div>
              ) : issuancesQuery.isError ? (
                <InlineErrorMessage
                  message="Could not load issued ID cards."
                  error={issuancesQuery.error}
                  onRetry={() => void issuancesQuery.refetch()}
                />
              ) : issuances.length === 0 ? (
                <EmptyState icon={IdCard} title="No ID cards issued yet" description="Issue a card above to preview and print." />
              ) : (
                <ul className="divide-y divide-border/60">
                  {issuances.map((card) => {
                    const selected = activePreview?.id === card.id;
                    return (
                      <li
                        key={card.id}
                        className={cn(
                          "flex flex-wrap items-center justify-between gap-2 py-2 text-xs transition-colors sm:flex-nowrap",
                          selected && "rounded-md bg-primary/5 px-2 -mx-2",
                        )}
                      >
                        <button
                          type="button"
                          aria-pressed={selected}
                          onClick={() => setPreviewId(card.id)}
                          className="flex min-w-0 flex-1 items-center gap-2.5 rounded-md py-0.5 text-left outline-none focus-visible:ring-2 focus-visible:ring-ring"
                        >
                          <UserAvatar name={card.employeeName} src={card.avatarUrl} className="h-8 w-8" />
                          <span className="min-w-0 flex-1">
                            <span className="block truncate font-semibold text-foreground">{card.employeeName}</span>
                            <span className="block truncate font-mono text-2xs text-muted-foreground">
                              {card.cardNumber} · {card.employeeCode}
                              <span className="font-sans sm:hidden"> · {card.templateName}</span>
                            </span>
                          </span>
                        </button>
                        <div className="flex shrink-0 items-center gap-1.5">
                          <Badge variant="outline" className="hidden sm:inline-flex">{card.templateName}</Badge>
                          <StatusBadge value={card.status} />
                          {canWrite && card.status === "ISSUED" && (
                            <Button
                              variant="ghost"
                              size="sm"
                              disabled={revokeCard.isPending && revokeTarget?.id === card.id}
                              onClick={() => setRevokeTarget(card)}
                              className="text-danger hover:bg-danger/10 hover:text-danger"
                            >
                              <Ban className="h-3 w-3" aria-hidden="true" /> Revoke
                            </Button>
                          )}
                        </div>
                      </li>
                    );
                  })}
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
              {templatesQuery.isLoading ? (
                <div className="space-y-2">{Array.from({ length: 2 }).map((_, i) => <Skeleton key={i} className="h-8 w-full" />)}</div>
              ) : templatesQuery.isError ? (
                <InlineErrorMessage
                  message="Could not load templates."
                  error={templatesQuery.error}
                  onRetry={() => void templatesQuery.refetch()}
                />
              ) : templates.length === 0 ? (
                <p className="text-xs text-muted-foreground">Using built-in standard template.</p>
              ) : (
                <ul className="divide-y divide-border/60">
                  {templates.map((t) => (
                    <li key={t.id} className="flex items-center justify-between gap-2 py-2 text-xs">
                      <div className="flex min-w-0 items-center gap-2">
                        <span
                          aria-hidden="true"
                          className="h-3 w-3 shrink-0 rounded-full border border-border"
                          style={{ backgroundColor: t.accentColor }}
                        />
                        <span className="truncate font-medium">{t.name}</span>
                        {t.subtitle && <span className="truncate text-2xs text-muted-foreground">· {t.subtitle}</span>}
                      </div>
                      <div className="flex shrink-0 items-center gap-1.5">
                        <Badge variant="outline">{t.validityMonths}m</Badge>
                        {t.isDefault && <Badge variant="success">Default</Badge>}
                        {canWrite && (
                          <Button
                            variant="ghost"
                            size="icon"
                            aria-label={`Delete template ${t.name}`}
                            disabled={deleteTemplate.isPending && deleteTplTarget?.id === t.id}
                            onClick={() => setDeleteTplTarget(t)}
                            className="text-danger hover:bg-danger/10 hover:text-danger"
                          >
                            <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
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

        {/* Live Printable CR80 Badge Preview */}
        <Card className="print-root h-fit print:border-0 print:shadow-none">
          <CardHeader className="no-print">
            <CardTitle as="h2" className="text-xs uppercase tracking-wider text-muted-foreground">Live Preview</CardTitle>
          </CardHeader>
          <CardContent className="flex flex-col items-center">
            {activePreview ? (
              <div className="w-full max-w-[248px] overflow-hidden rounded-lg border border-border bg-card shadow-xs print:mx-auto">
                <div className="px-3.5 py-3" style={{ backgroundColor: headerStyle.bg, color: headerStyle.fg }}>
                  <p className="truncate text-xs font-bold tracking-tight">{session?.tenant.name ?? "WorkZen HR"}</p>
                  <p className="truncate text-2xs opacity-90">{activePreview.subtitle || "Employee Identity Card"}</p>
                </div>
                <div className="flex flex-col items-center px-3.5 py-4 text-center">
                  <UserAvatar name={activePreview.employeeName} src={activePreview.avatarUrl} className="h-14 w-14 text-sm ring-2 ring-border" />
                  <p className="mt-2.5 w-full truncate text-sm font-bold text-foreground">{activePreview.employeeName}</p>
                  <p className="w-full truncate text-xs font-medium text-muted-foreground">
                    {activePreview.designationTitle ?? "Employee"}
                  </p>
                  <div className="mt-3 w-full space-y-1.5 border-t border-border/60 pt-2.5 text-2xs text-muted-foreground">
                    <div className="flex items-center justify-between gap-2">
                      <span className="shrink-0">Code</span>
                      <span className="min-w-0 truncate font-mono font-semibold text-foreground">{activePreview.employeeCode}</span>
                    </div>
                    <div className="flex items-center justify-between gap-2">
                      <span className="shrink-0">Dept</span>
                      <span className="min-w-0 truncate font-medium text-foreground">{activePreview.departmentName ?? "—"}</span>
                    </div>
                    <div className="flex items-center justify-between gap-2">
                      <span className="shrink-0">Valid Thru</span>
                      <span className="min-w-0 truncate font-medium text-foreground">{activePreview.expiresAt ? fmtDate(activePreview.expiresAt) : "—"}</span>
                    </div>
                  </div>
                  <div className="mt-3 flex w-full flex-col items-center text-foreground">
                    <MiniBarcode value={activePreview.barcodeValue} />
                    <span className="mt-1 font-mono text-2xs text-muted-foreground">{activePreview.barcodeValue}</span>
                  </div>
                </div>
              </div>
            ) : (
              <p className="py-6 text-center text-xs text-muted-foreground">Select or issue a card to preview.</p>
            )}
          </CardContent>
        </Card>
      </div>

      <ConfirmDialog
        open={Boolean(revokeTarget)}
        onOpenChange={(open) => { if (!open) setRevokeTarget(null); }}
        title="Revoke ID card?"
        description={`Card ${revokeTarget?.cardNumber ?? ""} for ${revokeTarget?.employeeName ?? "this employee"} will be marked revoked and cannot be re-activated.`}
        confirmLabel="Revoke card"
        destructive
        onConfirm={async () => {
          if (revokeTarget) await revokeCard.mutateAsync(revokeTarget.id);
        }}
      />

      <ConfirmDialog
        open={Boolean(deleteTplTarget)}
        onOpenChange={(open) => { if (!open) setDeleteTplTarget(null); }}
        title="Delete template?"
        description={`Template "${deleteTplTarget?.name ?? ""}" will be removed permanently.`}
        confirmLabel="Delete template"
        destructive
        onConfirm={async () => {
          if (deleteTplTarget) await deleteTemplate.mutateAsync(deleteTplTarget.id);
        }}
      />
    </>
  );
}
