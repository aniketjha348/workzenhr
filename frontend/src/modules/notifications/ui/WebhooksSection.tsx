"use client";

// Notifications — outbound webhook subscriptions (backend WebhookController,
// gated on notifications:manage_webhooks). Registers an HTTPS receiver per
// dotted event, shows the one-time signing secret, disables subscriptions and
// inspects recent delivery health (no payloads are exposed by the API).

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Check, Copy, Plus, Send, Webhook } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDateTime } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";

export const WEBHOOKS_URL = "/api/v1/tenant/notifications/webhooks";
export const WEBHOOKS_KEY = ["notifications", "webhooks"] as const;

export interface WebhookSubscriptionDTO {
  id: string;
  name: string | null;
  eventType: string;
  targetUrl: string;
  active: boolean;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
}

interface WebhookSubscriptionCreatedDTO {
  subscription: WebhookSubscriptionDTO;
  signingSecret: string;
}

interface WebhookDeliveryDTO {
  id: string;
  subscriptionId: string;
  eventType: string;
  status: string;
  attemptCount: number;
  lastError: string | null;
  lastResponseStatus: number | null;
  lastAttemptAt: string | null;
  nextAttemptAt: string | null;
  deliveredAt: string | null;
  createdAt: string;
}

const EMPTY_SUBSCRIPTIONS: WebhookSubscriptionDTO[] = [];

const DELIVERY_STYLES: Record<string, string> = {
  DELIVERED: "bg-success-subtle text-success border-success/25",
  PENDING: "bg-warning-subtle text-warning border-warning/30",
  FAILED: "bg-danger-subtle text-danger border-danger/25",
};

function DeliveryStatusBadge({ status }: { status: string }) {
  return (
    <Badge variant="outline" className={cn("text-xs", DELIVERY_STYLES[status] ?? "")}>
      {status}
    </Badge>
  );
}

function CopyField({ value, label }: { value: string; label: string }) {
  const [copied, setCopied] = useState(false);
  async function copy() {
    try {
      await navigator.clipboard.writeText(value);
      setCopied(true);
      toast.success(`${label} copied.`);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      toast.error(`Copy failed — select the ${label.toLowerCase()} and copy it manually.`);
    }
  }
  return (
    <div className="flex items-center gap-2">
      <Input readOnly value={value} aria-label={label} className="font-mono text-sm" onFocus={(e) => e.target.select()} />
      <Button variant="outline" onClick={() => void copy()}>
        {copied ? <Check className="mr-1.5 h-4 w-4 text-success" /> : <Copy className="mr-1.5 h-4 w-4" />}
        {copied ? "Copied" : "Copy"}
      </Button>
    </div>
  );
}

export function WebhooksSection({ canManage }: { canManage: boolean }) {
  const qc = useQueryClient();
  const [createOpen, setCreateOpen] = useState(false);
  const [created, setCreated] = useState<WebhookSubscriptionCreatedDTO | null>(null);
  const [disabling, setDisabling] = useState<WebhookSubscriptionDTO | null>(null);
  const [deliveriesFor, setDeliveriesFor] = useState<WebhookSubscriptionDTO | null>(null);

  const query = useQuery<WebhookSubscriptionDTO[]>({
    queryKey: WEBHOOKS_KEY,
    queryFn: () => api.get<WebhookSubscriptionDTO[]>(WEBHOOKS_URL),
    enabled: canManage,
  });
  const subscriptions = query.data ?? EMPTY_SUBSCRIPTIONS;

  const disable = useMutation({
    mutationFn: (id: string) => api.post<WebhookSubscriptionDTO>(`${WEBHOOKS_URL}/${id}/disable`),
    onSuccess: () => {
      toast.success("Webhook disabled — no further deliveries will be attempted.");
      setDisabling(null);
      void qc.invalidateQueries({ queryKey: WEBHOOKS_KEY });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const columns = useMemo<Column<WebhookSubscriptionDTO>[]>(() => [
    {
      key: "name",
      header: "Receiver",
      render: (s) => (
        <span className="leading-tight">
          <span className="block font-medium">{s.name ?? "Unnamed receiver"}</span>
          <span className="block max-w-[26ch] truncate font-mono text-xs text-muted-foreground">{s.targetUrl}</span>
        </span>
      ),
    },
    {
      key: "eventType",
      header: "Event",
      render: (s) => <Badge variant="outline" className="font-mono text-xs">{s.eventType}</Badge>,
    },
    {
      key: "active",
      header: "Status",
      render: (s) =>
        s.active ? (
          <Badge variant="outline" className="bg-success-subtle text-success border-success/25">Active</Badge>
        ) : (
          <Badge variant="outline" className="text-muted-foreground">Disabled</Badge>
        ),
    },
    { key: "created", header: "Created", render: (s) => fmtDateTime(s.createdAt) },
    {
      key: "actions",
      header: "",
      className: "w-52 text-right",
      render: (s) => (
        <div className="flex flex-wrap justify-end gap-1.5">
          <Button variant="outline" size="sm" className="h-7" onClick={() => setDeliveriesFor(s)}>
            <Send className="mr-1.5 h-3.5 w-3.5" /> Deliveries
          </Button>
          {s.active && (
            <Button
              variant="outline"
              size="sm"
              className="h-7 text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger"
              onClick={() => setDisabling(s)}
            >
              Disable
            </Button>
          )}
        </div>
      ),
    },
  ], []);

  if (!canManage) {
    return <RestrictedState what="manage webhook subscriptions — this needs the notifications:manage_webhooks permission" />;
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">
          {subscriptions.length} subscription{subscriptions.length === 1 ? "" : "s"} — each active receiver gets an HMAC-signed
          POST for its event. Non-loopback targets must be HTTPS.
        </p>
        <Button size="sm" onClick={() => setCreateOpen(true)}>
          <Plus className="mr-1.5 h-3.5 w-3.5" /> New webhook
        </Button>
      </div>

      <DataTable
        columns={columns}
        rows={subscriptions}
        rowKey={(s) => s.id}
        loading={query.isLoading}
        error={query.isError}
        onRetry={() => void query.refetch()}
        emptyTitle="No webhooks yet"
        emptyDescription="Subscribe a receiver URL to events like leave.decided or payroll.run.paid to push them out of WorkZen HR."
      />

      <CreateWebhookDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        onCreated={(payload) => {
          setCreateOpen(false);
          setCreated(payload);
        }}
      />

      <Dialog open={Boolean(created)} onOpenChange={(open) => !open && setCreated(null)}>
        <DialogContent className="sm:max-w-lg">
          <DialogHeader>
            <DialogTitle>Signing secret — shown once</DialogTitle>
            <DialogDescription>
              {created?.subscription.name ?? "The receiver"} will receive an HMAC signature header on every delivery.
              Only a hash of this secret is stored, so copy it into the receiver now.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-4">
            <p className="rounded-md border border-warning/30 bg-warning-subtle px-3 py-2.5 text-sm text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
              This secret cannot be recovered after you close this dialog. Rotate by creating a new subscription and
              disabling the old one.
            </p>
            {created && <CopyField value={created.signingSecret} label="Signing secret" />}
            <p className="text-xs text-muted-foreground">
              Deliveries are retried up to 5 times with backoff; delivery health stays visible under
              “Deliveries”.
            </p>
          </div>
          <DialogFooter>
            <Button onClick={() => setCreated(null)}>I&apos;ve saved it</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={Boolean(disabling)}
        onOpenChange={(open) => !open && setDisabling(null)}
        title={`Disable the webhook for ${disabling?.eventType ?? "this event"}?`}
        description="The receiver stops getting deliveries immediately. The subscription and its delivery history stay visible for audit."
        confirmLabel="Disable webhook"
        destructive
        onConfirm={async () => {
          if (disabling) await disable.mutateAsync(disabling.id);
        }}
      />

      <DeliveriesDialog subscription={deliveriesFor} onClose={() => setDeliveriesFor(null)} />
    </div>
  );
}

function CreateWebhookDialog({
  open,
  onOpenChange,
  onCreated,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onCreated: (payload: WebhookSubscriptionCreatedDTO) => void;
}) {
  const [name, setName] = useState("");
  const [eventType, setEventType] = useState("");
  const [targetUrl, setTargetUrl] = useState("");

  const create = useMutation({
    mutationFn: () =>
      api.post<WebhookSubscriptionCreatedDTO>(WEBHOOKS_URL, {
        name: name.trim() || null,
        eventType: eventType.trim(),
        targetUrl: targetUrl.trim(),
      }),
    onSuccess: (payload) => {
      toast.success("Webhook created — copy the signing secret now.");
      setName("");
      setEventType("");
      setTargetUrl("");
      onCreated(payload);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const eventValid = /^[a-zA-Z][a-zA-Z0-9_.-]*$/.test(eventType.trim());
  const urlValid = /^https?:\/\/[^\s]+$/i.test(targetUrl.trim());

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>New webhook</DialogTitle>
          <DialogDescription>
            WorkZen HR POSTs the event payload to your receiver with an HMAC signature header.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="webhook-name">Receiver name (optional)</Label>
            <Input
              id="webhook-name"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="People ops Slack relay"
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="webhook-event">Event type</Label>
            <Input
              id="webhook-event"
              value={eventType}
              onChange={(e) => setEventType(e.target.value)}
              placeholder="leave.decided"
              className="font-mono"
              autoComplete="off"
            />
            <p className="text-xs text-muted-foreground">
              Dotted event name, e.g. leave.requested, payroll.run.paid. Must start with a letter.
            </p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="webhook-url">Target URL</Label>
            <Input
              id="webhook-url"
              value={targetUrl}
              onChange={(e) => setTargetUrl(e.target.value)}
              placeholder="https://hooks.example.com/workzen"
              className="font-mono"
              autoComplete="off"
            />
            <p className="text-xs text-muted-foreground">
              HTTPS only, except http://localhost for local receivers. Private networks are rejected (SSRF guard).
            </p>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={create.isPending}>
            Cancel
          </Button>
          <Button
            onClick={() => create.mutate()}
            disabled={!eventValid || !urlValid || create.isPending}
          >
            {create.isPending ? "Creating…" : "Create webhook"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function DeliveriesDialog({
  subscription,
  onClose,
}: {
  subscription: WebhookSubscriptionDTO | null;
  onClose: () => void;
}) {
  const deliveries = useQuery<WebhookDeliveryDTO[]>({
    queryKey: ["notifications", "webhooks", subscription?.id, "deliveries"],
    queryFn: () =>
      api.get<WebhookDeliveryDTO[]>(`${WEBHOOKS_URL}/${subscription?.id}/deliveries?limit=50`),
    enabled: Boolean(subscription),
  });

  const rows = deliveries.data ?? [];

  return (
    <Dialog open={Boolean(subscription)} onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="sm:max-w-3xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Webhook className="h-4 w-4" aria-hidden="true" />
            {subscription?.eventType ?? "Webhook"} deliveries
          </DialogTitle>
          <DialogDescription>
            Recent delivery attempts for {subscription?.name ?? "this receiver"} — status, attempts and the last error.
          </DialogDescription>
        </DialogHeader>
        <div className="max-h-[60vh] overflow-y-auto">
          <DataTable
            columns={[
              { key: "created", header: "Queued", render: (d) => fmtDateTime(d.createdAt) },
              {
                key: "status",
                header: "Status",
                render: (d) => (
                  <span className="inline-flex flex-wrap items-center gap-1.5">
                    <DeliveryStatusBadge status={d.status} />
                    <span className="text-xs text-muted-foreground">attempt {d.attemptCount}/5</span>
                  </span>
                ),
              },
              {
                key: "response",
                header: "HTTP",
                render: (d) => (d.lastResponseStatus == null ? "—" : String(d.lastResponseStatus)),
              },
              {
                key: "lastAttempt",
                header: "Last attempt",
                render: (d) => (d.lastAttemptAt ? fmtDateTime(d.lastAttemptAt) : "—"),
              },
              {
                key: "error",
                header: "Last error",
                render: (d) =>
                  d.lastError ? (
                    <span className="block max-w-[40ch] truncate text-xs text-danger" title={d.lastError}>
                      {d.lastError}
                    </span>
                  ) : (
                    "—"
                  ),
              },
            ]}
            rows={rows}
            rowKey={(d) => d.id}
            loading={deliveries.isLoading}
            error={deliveries.isError}
            onRetry={() => void deliveries.refetch()}
            compact
            emptyTitle="No deliveries yet"
            emptyDescription="Deliveries appear here as soon as a matching event fires."
          />
        </div>
      </DialogContent>
    </Dialog>
  );
}
