"use client";

// My account > Sign-in & security > Sessions & devices.
// Lists the caller's live sessions from the backend and can revoke one device
// or every other device. The current device is labelled and signed out through
// the normal logout flow instead of a revoke button.
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { MonitorSmartphone } from "lucide-react";
import { toast } from "sonner";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { api } from "@/shared/middleware/client-api.client";

export interface SessionRow {
  id: string;
  userType: string;
  role: string;
  ip: string | null;
  userAgent: string | null;
  createdAt: string | null;
  lastUsedAt: string | null;
  expiresAt: string | null;
  current: boolean;
}

interface SessionList {
  rows: SessionRow[];
  total: number;
}

const SESSIONS_KEY = ["auth", "sessions", "TENANT"] as const;
const SESSIONS_PATH = "/api/v1/auth/sessions?scope=TENANT";

/** Friendly device name from the user agent (never rendered as raw HTML). */
export function deviceLabel(userAgent: string | null): string {
  if (!userAgent) return "Unknown device";
  if (/iphone|android|mobile/i.test(userAgent)) return "Mobile browser";
  if (/edg\//i.test(userAgent)) return "Microsoft Edge";
  if (/firefox/i.test(userAgent)) return "Firefox";
  if (/chrome|crios/i.test(userAgent)) return "Chrome";
  if (/safari/i.test(userAgent)) return "Safari";
  return "Web browser";
}

function when(value: string | null): string {
  if (!value) return "unknown time";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" });
}

export function SessionsCard() {
  const queryClient = useQueryClient();
  const sessions = useQuery({
    queryKey: SESSIONS_KEY,
    queryFn: () => api.get<SessionList>(SESSIONS_PATH),
  });
  const revoke = useMutation({
    mutationFn: (id: string) =>
      api.del(`/api/v1/auth/sessions/${encodeURIComponent(id)}?scope=TENANT`),
    onSuccess: () => {
      toast.success("Device signed out.");
      void queryClient.invalidateQueries({ queryKey: ["auth", "sessions"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });
  const revokeOthers = useMutation({
    mutationFn: () => api.post("/api/v1/auth/sessions/revoke-others?scope=TENANT"),
    onSuccess: () => {
      toast.success("Signed out on all other devices.");
      void queryClient.invalidateQueries({ queryKey: ["auth", "sessions"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = sessions.data?.rows ?? [];

  return (
    <Card>
      <CardHeader>
        <CardTitle as="h3" className="flex items-center gap-2 text-sm">
          <MonitorSmartphone className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
          Sessions & devices
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-3 text-sm">
        {sessions.isLoading ? (
          <p className="text-muted-foreground">Loading your sessions…</p>
        ) : sessions.error ? (
          <p role="alert" className="text-destructive">
            Could not load your sessions. Refresh and try again.
          </p>
        ) : rows.length === 0 ? (
          <p className="text-muted-foreground">You are signed in on this device.</p>
        ) : (
          <ul className="divide-y rounded-lg border">
            {rows.map((session) => (
              <li key={session.id}
                className="flex flex-wrap items-center justify-between gap-2 px-3 py-2">
                <div className="min-w-0">
                  <p className="flex flex-wrap items-center gap-1.5 font-medium">
                    {deviceLabel(session.userAgent)}
                    {session.current ? (
                      <span className="rounded-full bg-primary/10 px-2 py-0.5 text-2xs font-medium text-primary-strong">
                        This device
                      </span>
                    ) : null}
                  </p>
                  <p className="text-xs text-muted-foreground">
                    {session.ip || "IP hidden"} · Last used{" "}
                    {when(session.lastUsedAt ?? session.createdAt)}
                  </p>
                </div>
                {session.current ? null : (
                  <Button size="sm" variant="outline"
                    onClick={() => revoke.mutate(session.id)}
                    disabled={revoke.isPending}>
                    Sign out
                  </Button>
                )}
              </li>
            ))}
          </ul>
        )}
        <Button size="sm" variant="outline"
          onClick={() => revokeOthers.mutate()}
          disabled={revokeOthers.isPending || rows.length <= 1}>
          Sign out other devices
        </Button>
      </CardContent>
    </Card>
  );
}
