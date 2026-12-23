"use client";

// Read-only deployment-managed mail delivery status + OPERATIONS test-send.
// Status comes from GET /api/v1/platform/mail/status; the send button hits
// POST /api/v1/platform/mail/test-email and reports the real MailPort result.
import { useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Send } from "lucide-react";
import { toast } from "sonner";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { hasPlatformRank } from "@/shared/permissions/platform-roles";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import { api } from "@/shared/middleware/client-api.client";

export interface MailAttemptDTO {
  at: string;
  status: string;
  category: string | null;
  to: string;
  subject: string;
  detail: string | null;
}

export interface MailStatusDTO {
  adapter: string;
  enabled: boolean;
  fromAddress: string | null;
  smtpHost: string | null;
  smtpPort: number | null;
  recentAttempts: MailAttemptDTO[];
}

export interface MailTestResultDTO {
  status: string;
  detail: string | null;
}

type BadgeVariant = "success" | "warning" | "danger" | "neutral";

const ATTEMPT_VARIANT: Record<string, BadgeVariant> = {
  SENT: "success",
  NOT_CONFIGURED: "warning",
  FAILED: "danger",
  INVALID: "danger",
};

function formatAttemptTime(at: string): string {
  const date = new Date(at);
  return Number.isNaN(date.getTime()) ? at : date.toLocaleString();
}

export function MailDeliveryCard() {
  const queryClient = useQueryClient();
  const session = usePlatformSession();
  const canSend = hasPlatformRank(session?.user.role, "OPERATIONS");
  const [recipient, setRecipient] = useState("");
  const [formError, setFormError] = useState<string | null>(null);

  const { data: status, isLoading, error, refetch } = useQuery({
    queryKey: ["platform", "mail-status"],
    queryFn: ({ signal }) => api.get<MailStatusDTO>("/api/v1/platform/mail/status", signal),
  });

  const testMutation = useMutation({
    mutationFn: (to: string) =>
      api.post<MailTestResultDTO>("/api/v1/platform/mail/test-email", { to }),
    onSuccess: (result) => {
      if (result.status === "SENT") {
        toast.success("Test email sent.");
      } else {
        toast.error(
          `Mail test returned ${result.status}${result.detail ? `: ${result.detail}` : ""}`,
        );
      }
      setRecipient("");
      void queryClient.invalidateQueries({ queryKey: ["platform", "mail-status"] });
    },
    onError: (err: Error) => toast.error(err.message || "Failed to send test email."),
  });

  if (isLoading) {
    return (
      <Card className="shadow-xs">
        <CardHeader className="pb-4">
          <CardTitle as="h3" className="text-sm font-medium">Mail delivery</CardTitle>
        </CardHeader>
        <CardContent className="space-y-3">
          <Skeleton className="h-8 w-full" />
          <Skeleton className="h-4 w-2/3" />
          <Skeleton className="h-16 w-full" />
        </CardContent>
      </Card>
    );
  }

  if (error || !status) {
    return (
      <Card className="shadow-xs">
        <CardHeader className="pb-4">
          <CardTitle as="h3" className="text-sm font-medium">Mail delivery</CardTitle>
        </CardHeader>
        <CardContent>
          <InlineErrorMessage
            message={(error as Error)?.message ?? "Could not load mail delivery status."}
            error={error}
            onRetry={() => void refetch()}
          />
        </CardContent>
      </Card>
    );
  }

  const isSmtp = status.adapter === "SMTP";
  const configBlocksSend = !isSmtp || !status.enabled;
  const controlsDisabled = !canSend || configBlocksSend || testMutation.isPending;

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    if (controlsDisabled) return;
    const trimmed = recipient.trim();
    if (!trimmed) {
      setFormError("Enter a recipient email address.");
      return;
    }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmed)) {
      setFormError("Enter a valid email address.");
      return;
    }
    setFormError(null);
    testMutation.mutate(trimmed);
  };

  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <CardTitle as="h3" className="text-sm font-medium">Mail delivery</CardTitle>
          <Badge variant={isSmtp ? "success" : "warning"}>{status.adapter}</Badge>
        </div>
      </CardHeader>
      <CardContent className="space-y-4">
        <p className="rounded-md border bg-muted/40 px-3 py-2 text-xs text-muted-foreground">
          Outbound mail is configured via deployment environment variables (`workzenhr.mail.*`);
          values here are read-only.
        </p>

        <dl className="grid gap-3 text-xs sm:grid-cols-3">
          <div className="min-w-0">
            <dt className="text-muted-foreground">From</dt>
            <dd className="truncate font-medium">{status.fromAddress ?? "Not configured"}</dd>
          </div>
          <div className="min-w-0">
            <dt className="text-muted-foreground">SMTP host</dt>
            <dd className="truncate font-mono font-medium">{status.smtpHost ?? "Not configured"}</dd>
          </div>
          <div className="min-w-0">
            <dt className="text-muted-foreground">SMTP port</dt>
            <dd className="font-mono font-medium">{status.smtpPort ?? "—"}</dd>
          </div>
        </dl>

        <div className="space-y-2 border-t pt-4">
          <h4 className="text-xs font-semibold">Recent attempts</h4>
          {status.recentAttempts.length === 0 ? (
            <p className="text-xs text-muted-foreground">No mail attempts recorded yet.</p>
          ) : (
            <ul aria-label="Recent mail attempts" className="space-y-2">
              {status.recentAttempts.map((attempt, index) => (
                <li
                  key={`${attempt.at}-${attempt.to}-${index}`}
                  className="rounded-lg border px-3 py-2 text-xs"
                >
                  <div className="flex flex-wrap items-center gap-2">
                    <Badge variant={ATTEMPT_VARIANT[attempt.status] ?? "neutral"}>
                      {attempt.status}
                    </Badge>
                    <span className="font-medium">{attempt.to}</span>
                    {attempt.category && (
                      <span className="text-muted-foreground">{attempt.category}</span>
                    )}
                    <span className="ml-auto text-muted-foreground">
                      {formatAttemptTime(attempt.at)}
                    </span>
                  </div>
                  {(attempt.subject || attempt.detail) && (
                    <p className="mt-1 text-muted-foreground">
                      {attempt.subject}
                      {attempt.detail ? ` — ${attempt.detail}` : ""}
                    </p>
                  )}
                </li>
              ))}
            </ul>
          )}
        </div>

        <form onSubmit={onSubmit} noValidate className="space-y-2 border-t pt-4">
          <h4 className="text-xs font-semibold">Send a test email</h4>
          <div className="grid gap-1.5">
            <Label htmlFor="mail-test-recipient" className="text-xs">Test recipient</Label>
            <Input
              id="mail-test-recipient"
              type="email"
              maxLength={120}
              value={recipient}
              onChange={(e) => setRecipient(e.target.value)}
              placeholder="you@workzenhr.in"
              disabled={controlsDisabled}
            />
          </div>
          {!canSend && (
            <p className="text-xs text-muted-foreground">
              Only OPERATIONS+ operators can send a test email.
            </p>
          )}
          {canSend && configBlocksSend && (
            <p className="text-xs text-muted-foreground">
              Log-only: configure deployment SMTP and workzenhr.mail.enabled=true.
            </p>
          )}
          {formError && <p role="alert" className="text-xs text-danger">{formError}</p>}
          <div className="flex justify-end">
            <MutButton
              type="submit"
              size="sm"
              loading={testMutation.isPending}
              disabled={!canSend || configBlocksSend}
            >
              <Send className="mr-1 h-3.5 w-3.5" aria-hidden="true" />
              Send test email
            </MutButton>
          </div>
        </form>
      </CardContent>
    </Card>
  );
}
