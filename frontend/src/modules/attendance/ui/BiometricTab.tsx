"use client";

// Attendance — "Biometric" tab (Wave BF, permission attendance:manage_devices).
// Devices, connectors (show-once tokens), employee mappings, sync health and
// the failed/unmapped event queues. Hardware compatibility is never claimed:
// catalogue rows are labelled PENDING until lab-verified (see
// docs/biometric/BIOMETRIC_VENDOR_COMPATIBILITY.md).

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Copy, KeyRound, Plus, RefreshCw } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { Column } from "@/components/shared/DataTable";
import { DataTable } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { StatChip } from "./StatChip";
import { BiometricDeviceDialog, verificationBadge, type DeviceForm } from "./BiometricDeviceDialog";
import { BiometricMappingDialog, type CsvRow, type MappingForm } from "./BiometricMappingDialog";
import {
  BIOMETRIC_BASE,
  type AttendanceEventDto,
  type ConnectorDto,
  type DashboardDto,
  type DeviceDto,
  type DeviceModelDto,
  type EmployeeOption,
  type MappingCsvResult,
  type MappingDto,
  type TokenMintedDto,
} from "./biometric-types";

function formatInstant(value: string | null): string {
  if (!value) return "—";
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? value : d.toLocaleString();
}

export function statusPill(status: string | null): { text: string; className: string } {
  switch (status) {
    case "CONNECTED":
    case "APPLIED":
    case "ACTIVE":
      return { text: status, className: "bg-success/15 text-success dark:text-success" };
    case "FAILED":
    case "ERROR":
    case "REVOKED":
      return { text: status ?? "—", className: "bg-danger/15 text-danger dark:text-danger" };
    case "UNMAPPED":
    case "DISCONNECTED":
      return { text: status, className: "bg-warning/15 text-warning dark:text-warning" };
    case "CONFLICT":
      return { text: status, className: "bg-warning-subtle text-warning dark:text-warning" };
    default:
      return { text: status ?? "—", className: "bg-muted text-muted-foreground" };
  }
}

function Pill({ value }: { value: string | null }) {
  const pill = statusPill(value);
  return (
    <span className={`inline-flex items-center rounded-full px-2 py-0.5 text-2xs font-medium ${pill.className}`}>
      {pill.text}
    </span>
  );
}

const ALL_DEVICES = "__all__";

export function BiometricTab() {
  const qc = useQueryClient();
  // G1 defence-in-depth: mirror the page gate (AttendancePage biometric tab)
  // inside the tab so admin actions never render without the perm. The
  // server remains authoritative.
  const canManageDevices = hasPerm(usePermissions(), "attendance:manage_devices");
  const invalidateBiometric = useCallback(() => {
    qc.invalidateQueries({ queryKey: ["att", "biometric"] });
  }, [qc]);

  const dashboard = useQuery({
    queryKey: ["att", "biometric", "dashboard"],
    queryFn: () => api.get<DashboardDto>(`${BIOMETRIC_BASE}/dashboard`),
  });
  const models = useQuery({
    queryKey: ["att", "biometric", "models"],
    queryFn: () => api.get<DeviceModelDto[]>(`${BIOMETRIC_BASE}/models`),
  });
  const devices = useQuery({
    queryKey: ["att", "biometric", "devices"],
    queryFn: () => api.get<DeviceDto[]>(`${BIOMETRIC_BASE}/devices`),
  });
  const connectors = useQuery({
    queryKey: ["att", "biometric", "connectors"],
    queryFn: () => api.get<ConnectorDto[]>(`${BIOMETRIC_BASE}/connectors`),
  });
  const employees = useQuery({
    queryKey: ["att", "biometric", "employees"],
    queryFn: () => api.get<{ rows: EmployeeOption[] }>("/api/v1/tenant/employees/options?limit=200"),
  });
  const failedEvents = useQuery({
    queryKey: ["att", "biometric", "events-failed"],
    queryFn: () => api.get<AttendanceEventDto[]>(`${BIOMETRIC_BASE}/events/failed?limit=50`),
  });
  const unmappedEvents = useQuery({
    queryKey: ["att", "biometric", "events-unmapped"],
    queryFn: () => api.get<AttendanceEventDto[]>(`${BIOMETRIC_BASE}/events/unmapped?limit=50`),
  });

  const deviceRows = devices.data ?? [];
  const connectorRows = connectors.data ?? [];
  const modelRows = models.data ?? [];
  const employeeRows = employees.data?.rows ?? [];

  const [selectedDeviceId, setSelectedDeviceId] = useState<string>(ALL_DEVICES);
  const firstDeviceId = deviceRows[0]?.id;
  const effectiveDeviceId = selectedDeviceId !== ALL_DEVICES ? selectedDeviceId : firstDeviceId;

  const mappings = useQuery({
    queryKey: ["att", "biometric", "mappings", effectiveDeviceId ?? "none"],
    queryFn: () =>
      api.get<MappingDto[]>(`${BIOMETRIC_BASE}/mappings?deviceId=${encodeURIComponent(effectiveDeviceId ?? "")}`),
    enabled: !!effectiveDeviceId,
  });

  const [deviceDialogOpen, setDeviceDialogOpen] = useState(false);
  const [mappingDialogOpen, setMappingDialogOpen] = useState(false);
  const [connectorDialogOpen, setConnectorDialogOpen] = useState(false);
  const [connectorName, setConnectorName] = useState("");
  const [shownToken, setShownToken] = useState<TokenMintedDto | null>(null);
  const [tokenDialogOpen, setTokenDialogOpen] = useState(false);

  const createDevice = useMutation({
    mutationFn: (form: DeviceForm) =>
      api.post(`${BIOMETRIC_BASE}/devices`, {
        modelId: form.modelId,
        serialNumber: form.serialNumber.trim(),
        label: form.label.trim() || null,
        locationLabel: form.locationLabel.trim() || null,
        ipAddress: form.ipAddress.trim() || null,
        port: form.port ? Number(form.port) : null,
        connectorId: form.connectorId || null,
        punchPolicy: form.punchPolicy,
        autoMapByEmployeeCode: form.autoMapByEmployeeCode,
      }),
    onSuccess: () => {
      toast.success("Device registered.");
      setDeviceDialogOpen(false);
      invalidateBiometric();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const testConnection = useMutation({
    mutationFn: (device: DeviceDto) =>
      api.post<{ status: string; message: string }>(`${BIOMETRIC_BASE}/devices/${device.id}/test-connection`, {}),
    onSuccess: (res) => toast(res.message),
    onError: (err: Error) => toast.error(err.message),
  });

  const disableDevice = useMutation({
    mutationFn: (device: DeviceDto) => api.post(`${BIOMETRIC_BASE}/devices/${device.id}/disable`, {}),
    onSuccess: () => {
      toast.success("Device disabled. Its events will be rejected at ingestion.");
      invalidateBiometric();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const createConnector = useMutation({
    mutationFn: (name: string) => api.post(`${BIOMETRIC_BASE}/connectors`, { name: name.trim() }),
    onSuccess: () => {
      toast.success("Connector created. Mint a token to connect it.");
      setConnectorDialogOpen(false);
      setConnectorName("");
      invalidateBiometric();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const mintToken = useMutation({
    mutationFn: (args: { connector: ConnectorDto; rotate: boolean }) =>
      api.post<TokenMintedDto>(`${BIOMETRIC_BASE}/connectors/${args.connector.id}/${args.rotate ? "rotate-token" : "mint-token"}`, {}),
    onSuccess: (res) => {
      setShownToken(res);
      setTokenDialogOpen(true);
      invalidateBiometric();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const revokeConnector = useMutation({
    mutationFn: (connector: ConnectorDto) => api.post(`${BIOMETRIC_BASE}/connectors/${connector.id}/revoke`, {}),
    onSuccess: () => {
      toast.success("Connector revoked. Its token no longer authenticates.");
      invalidateBiometric();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const saveMapping = useMutation({
    mutationFn: (form: MappingForm) =>
      api.post(`${BIOMETRIC_BASE}/mappings`, {
        deviceId: form.deviceId,
        deviceEmployeeCode: form.deviceEmployeeCode.trim(),
        employeeId: form.employeeId,
        note: form.note.trim() || null,
      }),
    onSuccess: () => {
      toast.success("Mapping saved.");
      setMappingDialogOpen(false);
      invalidateBiometric();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const importCsv = useMutation({
    mutationFn: (args: { deviceId: string; rows: CsvRow[] }) =>
      api.post<MappingCsvResult>(`${BIOMETRIC_BASE}/mappings/import`, { deviceId: args.deviceId, rows: args.rows }),
    onSuccess: (res) => {
      toast.success(`Imported ${res.imported} mapping(s).`);
      if (res.errors.length > 0) {
        toast.error(`${res.errors.length} row(s) skipped: ${res.errors[0]}`);
      }
      setMappingDialogOpen(false);
      invalidateBiometric();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const removeMapping = useMutation({
    mutationFn: (mapping: MappingDto) =>
      api.del(`${BIOMETRIC_BASE}/mappings?deviceId=${encodeURIComponent(mapping.deviceId)}&deviceEmployeeCode=${encodeURIComponent(mapping.deviceEmployeeCode)}`),
    onSuccess: () => {
      toast.success("Mapping removed. Future punches from that code will be UNMAPPED.");
      invalidateBiometric();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const reprocess = useMutation({
    mutationFn: (event: AttendanceEventDto) => api.post(`${BIOMETRIC_BASE}/events/${event.id}/reprocess`, {}),
    onSuccess: () => {
      toast.success("Event reprocessed.");
      invalidateBiometric();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const copyToken = useCallback(async () => {
    if (!shownToken) return;
    try {
      await navigator.clipboard.writeText(shownToken.token);
      toast.success("Token copied.");
    } catch {
      toast.error("Copy failed — select and copy the token manually.");
    }
  }, [shownToken]);

  const dash = dashboard.data;
  const dashUnavailable = dashboard.isLoading || dashboard.isError;
  const actionBusy = createDevice.isPending || createConnector.isPending || mintToken.isPending || saveMapping.isPending || importCsv.isPending;

  const deviceColumns = useMemo<Column<DeviceDto>[]>(() => [
    {
      key: "device",
      header: "Device",
      render: (d) => (
        <span>
          <span className="font-medium">{d.label ?? d.serialNumber}</span>
          <span className="block text-xs text-muted-foreground">
            {d.vendor ?? "—"} {d.model ?? ""} · {d.serialNumber}
          </span>
        </span>
      ),
    },
    {
      key: "verification",
      header: "Verification",
      render: (d) => {
        const badge = verificationBadge(d.verificationStatus);
        return (
          <span className={`inline-flex items-center rounded-full px-2 py-0.5 text-2xs font-medium ${badge.className}`}>
            {badge.text}
          </span>
        );
      },
    },
    { key: "status", header: "Status", render: (d) => <Pill value={d.status} /> },
    {
      key: "lastSeenAt",
      header: "Last seen / sync",
      render: (d) => (
        <span className="text-xs">
          {formatInstant(d.lastSeenAt)}
          <span className="block text-muted-foreground">sync {formatInstant(d.lastSyncAt)}</span>
        </span>
      ),
    },
    {
      key: "actions",
      header: "Actions",
      render: (d) =>
        canManageDevices ? (
          <span className="flex flex-wrap gap-1.5">
            <Button variant="outline" size="sm" disabled={testConnection.isPending} onClick={() => testConnection.mutate(d)}>
              Test connection
            </Button>
            {d.status !== "DISABLED" && (
              <Button variant="outline" size="sm" disabled={disableDevice.isPending} onClick={() => disableDevice.mutate(d)}>
                Disable
              </Button>
            )}
          </span>
        ) : (
          <span className="text-muted-foreground">—</span>
        ),
    },
  ], [testConnection, disableDevice, canManageDevices]);

  const connectorColumns = useMemo<Column<ConnectorDto>[]>(() => [
    {
      key: "connector",
      header: "Connector",
      render: (c) => (
        <span>
          <span className="font-medium">{c.name}</span>
          <span className="block text-xs text-muted-foreground">
            {c.version ?? "version n/a"} · last seen {formatInstant(c.lastSeenAt)}
          </span>
        </span>
      ),
    },
    { key: "status", header: "Status", render: (c) => <Pill value={c.status} /> },
    {
      key: "token",
      header: "Token",
      render: (c) => (
        <span className="text-xs text-muted-foreground">
          {c.hasToken ? `Set (rotated ${formatInstant(c.tokenRotatedAt)})` : "None minted"}
        </span>
      ),
    },
    {
      key: "actions",
      header: "Actions",
      render: (c) =>
        canManageDevices ? (
          <span className="flex flex-wrap gap-1.5">
            <Button variant="outline" size="sm" disabled={mintToken.isPending || c.status === "REVOKED"} onClick={() => mintToken.mutate({ connector: c, rotate: c.hasToken })}>
              <KeyRound className="mr-1 h-3.5 w-3.5" />
              {c.hasToken ? "Rotate token" : "Mint token"}
            </Button>
            {c.status !== "REVOKED" && (
              <Button variant="outline" size="sm" disabled={revokeConnector.isPending} onClick={() => revokeConnector.mutate(c)}>
                Revoke
              </Button>
            )}
          </span>
        ) : (
          <span className="text-muted-foreground">—</span>
        ),
    },
  ], [mintToken, revokeConnector, canManageDevices]);

  const mappingColumns = useMemo<Column<MappingDto>[]>(() => [
    {
      key: "deviceCode",
      header: "Device code",
      render: (m) => <span className="font-medium tabular-nums">{m.deviceEmployeeCode}</span>,
    },
    {
      key: "employee",
      header: "Employee",
      render: (m) => (
        <span>
          {m.employeeName ?? m.employeeId}
          <span className="block text-xs text-muted-foreground">{m.employeeCode ?? ""}</span>
        </span>
      ),
    },
    { key: "source", header: "Source", render: (m) => m.source ?? "—" },
    { key: "validFrom", header: "Valid from", render: (m) => formatInstant(m.validFrom) },
    {
      key: "actions",
      header: "Actions",
      render: (m) =>
        m.validTo ? (
          <span className="text-xs text-muted-foreground">Closed {formatInstant(m.validTo)}</span>
        ) : canManageDevices ? (
          <Button variant="outline" size="sm" disabled={removeMapping.isPending} onClick={() => removeMapping.mutate(m)}>
            Remove
          </Button>
        ) : (
          <span className="text-muted-foreground">—</span>
        ),
    },
  ], [removeMapping, canManageDevices]);

  const eventColumns = useMemo<Column<AttendanceEventDto>[]>(() => [
    {
      key: "occurredAt",
      header: "Punch",
      render: (e) => (
        <span>
          <span className="font-medium tabular-nums">{formatInstant(e.occurredAt)}</span>
          <span className="block text-xs text-muted-foreground">
            device code {e.deviceEmployeeCode} · {e.verificationMethod ?? "—"}
          </span>
        </span>
      ),
    },
    { key: "eventType", header: "Type", render: (e) => e.eventType ?? "—" },
    { key: "status", header: "Status", render: (e) => <Pill value={e.status} /> },
    {
      key: "reason",
      header: "Reason",
      render: (e) => <span className="text-xs text-muted-foreground">{e.rejectReason ?? "—"}</span>,
    },
    {
      key: "actions",
      header: "Actions",
      render: (e) =>
        canManageDevices ? (
          <Button variant="outline" size="sm" disabled={reprocess.isPending} onClick={() => reprocess.mutate(e)}>
            <RefreshCw className="mr-1 h-3.5 w-3.5" /> Reprocess
          </Button>
        ) : (
          <span className="text-muted-foreground">—</span>
        ),
    },
  ], [reprocess, canManageDevices]);

  const handleRetry = useCallback(() => {
    void dashboard.refetch();
    void devices.refetch();
    void connectors.refetch();
  }, [dashboard, devices, connectors]);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">
          Physical terminals feed this workspace through a LAN connector. Punch logs only — no biometric templates are stored.
        </p>
        <div className="flex flex-wrap gap-2">
          <Button variant="outline" onClick={handleRetry}>
            <RefreshCw className="mr-1.5 h-4 w-4" /> Refresh
          </Button>
          {canManageDevices && (
            <>
              <Button variant="outline" onClick={() => setConnectorDialogOpen(true)}>
                <Plus className="mr-1.5 h-4 w-4" /> Add connector
              </Button>
              <Button onClick={() => setDeviceDialogOpen(true)}>
                <Plus className="mr-1.5 h-4 w-4" /> Register device
              </Button>
            </>
          )}
        </div>
      </div>

      <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
        <StatChip label="Devices" value={dash?.totalDevices ?? "—"} hint={dashUnavailable ? "—" : `${dash?.connectedDevices ?? 0} connected now`} dot="var(--success)" />
        <StatChip label="Needs attention" value={dash?.attentionDevices ?? "—"} hint="error or stale devices" dot="var(--warning)" />
        <StatChip label="Last sync" value={formatInstant(dash?.lastSyncAt ?? null)} hint={dashUnavailable ? "—" : `${dash?.totalConnectors ?? 0} connector(s)`} />
        <StatChip label="Events to review" value={dash?.pendingEvents ?? "—"} hint={dashUnavailable ? "—" : `${dash?.unmappedEvents ?? 0} unmapped · ${dash?.conflictEvents ?? 0} conflict`} dot="var(--danger)" />
      </div>
      {dashboard.isError && <p className="text-xs text-danger dark:text-danger">Couldn't load dashboard stats.</p>}

      <section className="space-y-3">
        <h3 className="text-sm font-semibold">Devices</h3>
        {deviceRows.length === 0 && !devices.isLoading && !devices.isError ? (
          <EmptyState
            title="No biometric devices registered"
            description="Register a terminal, create a connector on the office LAN, mint its token, then link the two."
          />
        ) : (
          <DataTable
            columns={deviceColumns}
            rows={deviceRows}
            loading={devices.isLoading}
            error={devices.isError}
            onRetry={() => void devices.refetch()}
            rowKey={(d) => d.id}
            compact
            emptyTitle="No devices"
          />
        )}
      </section>

      <section className="space-y-3">
        <h3 className="text-sm font-semibold">Connectors</h3>
        {connectorRows.length === 0 && !connectors.isLoading && !connectors.isError ? (
          <EmptyState title="No connectors yet" description="A connector is the small service that polls/pushes device logs to Workzen HR over HTTPS." />
        ) : (
          <DataTable
            columns={connectorColumns}
            rows={connectorRows}
            loading={connectors.isLoading}
            error={connectors.isError}
            onRetry={() => void connectors.refetch()}
            rowKey={(c) => c.id}
            compact
            emptyTitle="No connectors"
          />
        )}
      </section>

      <section className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-sm font-semibold">Employee mappings</h3>
          <div className="flex items-center gap-2">
            <Select value={effectiveDeviceId ?? ALL_DEVICES} onValueChange={setSelectedDeviceId}>
              <SelectTrigger className="w-56" aria-label="Device for mappings">
                <SelectValue placeholder="Select device" />
              </SelectTrigger>
              <SelectContent>
                {deviceRows.map((d) => (
                  <SelectItem key={d.id} value={d.id}>
                    {d.label ?? d.serialNumber}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            {canManageDevices && (
              <Button variant="outline" size="sm" onClick={() => setMappingDialogOpen(true)} disabled={deviceRows.length === 0}>
                <Plus className="mr-1.5 h-4 w-4" /> Map employee / import CSV
              </Button>
            )}
          </div>
        </div>
        <DataTable
          columns={mappingColumns}
          rows={mappings.data ?? []}
          loading={mappings.isLoading}
          error={mappings.isError}
          onRetry={() => void mappings.refetch()}
          rowKey={(m) => m.id}
          compact
          emptyTitle="No mappings for this device"
          emptyDescription="Map a device code to an employee, or auto-map by employee code on the device."
        />
      </section>

      <section className="space-y-3">
        <h3 className="text-sm font-semibold">Failed / conflict events</h3>
        <DataTable
          columns={eventColumns}
          rows={failedEvents.data ?? []}
          loading={failedEvents.isLoading}
          error={failedEvents.isError}
          onRetry={() => void failedEvents.refetch()}
          rowKey={(e) => e.id}
          compact
          emptyTitle="No failed events"
          emptyDescription="Rejected or conflicting punches land here for review instead of overwriting attendance."
        />
      </section>

      <section className="space-y-3">
        <h3 className="text-sm font-semibold">Unmapped events</h3>
        <p className="text-xs text-muted-foreground">
          Punches whose device code has no employee mapping yet. Create the mapping above, then reprocess.
        </p>
        <DataTable
          columns={eventColumns}
          rows={unmappedEvents.data ?? []}
          loading={unmappedEvents.isLoading}
          error={unmappedEvents.isError}
          onRetry={() => void unmappedEvents.refetch()}
          rowKey={(e) => e.id}
          compact
          emptyTitle="Nothing unmapped"
          emptyDescription="Every received punch resolved to an employee."
        />
      </section>

      <BiometricDeviceDialog
        open={deviceDialogOpen}
        onOpenChange={setDeviceDialogOpen}
        models={modelRows}
        connectors={connectorRows}
        modelsUnavailable={models.isError}
        loading={createDevice.isPending}
        onSave={(form) => createDevice.mutate(form)}
      />

      <BiometricMappingDialog
        open={mappingDialogOpen}
        onOpenChange={setMappingDialogOpen}
        devices={deviceRows}
        employees={employeeRows}
        employeesUnavailable={employees.isError}
        loading={actionBusy}
        onSave={(form) => saveMapping.mutate(form)}
        onImportCsv={(deviceId, rows) => importCsv.mutate({ deviceId, rows })}
      />

      <Dialog open={connectorDialogOpen} onOpenChange={setConnectorDialogOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Add connector</DialogTitle>
            <DialogDescription>
              Name the LAN machine that will run the Workzen connector service. You mint its token next.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-1.5">
            <Label htmlFor="bio-connector-name">Connector name</Label>
            <Input
              id="bio-connector-name"
              value={connectorName}
              onChange={(e) => setConnectorName(e.target.value)}
              placeholder="e.g. Gate-PC (office LAN)"
            />
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setConnectorDialogOpen(false)}>Cancel</Button>
            <Button disabled={!connectorName.trim() || createConnector.isPending} onClick={() => createConnector.mutate(connectorName)}>
              Create connector
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <Dialog open={tokenDialogOpen} onOpenChange={setTokenDialogOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Connector token</DialogTitle>
            <DialogDescription>
              Shown once — Workzen HR stores only its hash. Copy it into the connector config now;
              rotating later invalidates this token.
            </DialogDescription>
          </DialogHeader>
          <div className="flex items-center gap-2">
            <code className="min-w-0 flex-1 truncate rounded-md border bg-muted px-3 py-2 text-xs">{shownToken?.token}</code>
            <Button variant="outline" size="sm" onClick={() => void copyToken()}>
              <Copy className="mr-1 h-3.5 w-3.5" /> Copy
            </Button>
          </div>
          <DialogFooter>
            <Button onClick={() => setTokenDialogOpen(false)}>Done</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
}
