"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Megaphone, Send } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";

// ---------- Composer ----------

export function Composer() {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const [form, setForm] = useState({
    title: "",
    body: "",
    audience: "ALL",
    departmentId: "",
    priority: "NORMAL",
    pinned: false,
    expiresAt: "",
  });

  const departmentsQ = useQuery({
    queryKey: ["departments"],
    queryFn: () => api.get<{ departments: { id: string; name: string }[] }>("/api/v1/tenant/organization"),
    enabled: hasPerm(permissions, "org:read"),
  });

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/announcements", {
        title: form.title.trim(),
        body: form.body.trim(),
        audience: form.audience,
        ...(form.audience === "DEPARTMENT" && form.departmentId ? { departmentId: form.departmentId } : {}),
        priority: form.priority,
        pinned: form.pinned,
        ...(form.expiresAt ? { expiresAt: form.expiresAt } : {}),
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["announcements"] });
      toast.success("Announcement published.", { description: "Affected users have been notified." });
      setForm((f) => ({ ...f, title: "", body: "", pinned: false, expiresAt: "" }));
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const valid =
    form.title.trim().length >= 1 &&
    form.body.trim().length >= 1 &&
    (form.audience === "ALL" || !!form.departmentId);

  return (
    <Card className="shadow-xs">
      <CardContent className="p-4">
        <form
          className="space-y-3"
          onSubmit={(e) => {
            e.preventDefault();
            if (valid && !mutation.isPending) mutation.mutate();
          }}
        >
        <div className="flex items-center gap-2">
          <Megaphone className="h-4 w-4 text-primary" aria-hidden="true" />
          <p className="text-sm font-semibold">New announcement</p>
        </div>
        <Input
          value={form.title}
          onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))}
          placeholder="Title — e.g. Diwali office timings"
          aria-label="Announcement title"
          required
          aria-required="true"
        />
        <Textarea
          value={form.body}
          onChange={(e) => setForm((f) => ({ ...f, body: e.target.value }))}
          placeholder="Share the details with your workspace…"
          aria-label="Announcement details"
          required
          aria-required="true"
          rows={3}
        />
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <div className="space-y-1.5">
            <Label id="ann-audience-label" className="text-xs text-muted-foreground">Audience</Label>
            <Select value={form.audience} onValueChange={(v) => setForm((f) => ({ ...f, audience: v }))}>
              <SelectTrigger id="ann-audience" aria-labelledby="ann-audience-label" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="ALL">Everyone</SelectItem>
                <SelectItem value="DEPARTMENT">Department</SelectItem>
              </SelectContent>
            </Select>
          </div>
          {form.audience === "DEPARTMENT" && (
            <div className="space-y-1.5">
              <Label id="ann-department-label" className="text-xs text-muted-foreground">Department</Label>
              {departmentsQ.isLoading ? (
                <Select value={form.departmentId} onValueChange={(v) => setForm((f) => ({ ...f, departmentId: v }))} disabled>
                  <SelectTrigger id="ann-department" aria-labelledby="ann-department-label" className="w-full"><SelectValue placeholder="Loading departments…" /></SelectTrigger>
                </Select>
              ) : departmentsQ.error ? (
                <div className="space-y-1.5" role="alert">
                  <p className="text-sm text-destructive">Could not load departments.</p>
                  <Select value={form.departmentId} onValueChange={(v) => setForm((f) => ({ ...f, departmentId: v }))} disabled>
                    <SelectTrigger id="ann-department" aria-labelledby="ann-department-label" className="w-full"><SelectValue placeholder="Select department" /></SelectTrigger>
                  </Select>
                  <Button type="button" variant="outline" size="sm" onClick={() => departmentsQ.refetch()}>Try again</Button>
                </div>
              ) : (departmentsQ.data?.departments ?? []).length === 0 ? (
                <p className="text-sm text-muted-foreground">No departments available. Department-targeted announcements cannot be created.</p>
              ) : (
                <Select value={form.departmentId} onValueChange={(v) => setForm((f) => ({ ...f, departmentId: v }))}>
                  <SelectTrigger id="ann-department" aria-labelledby="ann-department-label" className="w-full"><SelectValue placeholder="Select department" /></SelectTrigger>
                  <SelectContent>
                    {(departmentsQ.data?.departments ?? []).map((d) => (
                      <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              )}
            </div>
          )}
          <div className="space-y-1.5">
            <Label id="ann-priority-label" className="text-xs text-muted-foreground">Priority</Label>
            <Select value={form.priority} onValueChange={(v) => setForm((f) => ({ ...f, priority: v }))}>
              <SelectTrigger id="ann-priority" aria-labelledby="ann-priority-label" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="NORMAL">Normal</SelectItem>
                <SelectItem value="HIGH">High</SelectItem>
                <SelectItem value="URGENT">Urgent</SelectItem>
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="ann-expires-on" className="text-xs text-muted-foreground">Expires on (optional)</Label>
            <Input id="ann-expires-on" type="date" value={form.expiresAt} onChange={(e) => setForm((f) => ({ ...f, expiresAt: e.target.value }))} />
          </div>
        </div>
        <div className="flex items-center justify-between gap-3 rounded-lg border px-3 py-2.5">
          <div className="min-w-0">
            <p className="text-sm font-medium">Pin to top</p>
            <p className="text-xs text-muted-foreground">Pinned announcements stay at the top of the feed for everyone.</p>
          </div>
          <Switch
            checked={form.pinned}
            onCheckedChange={(v) => setForm((f) => ({ ...f, pinned: v }))}
            aria-label="Pin announcement to top"
          />
        </div>
        <div className="flex justify-end">
          <MutButton type="submit" loading={mutation.isPending} disabled={!valid}>
            <Send className="mr-1.5 h-4 w-4" aria-hidden="true" /> Publish
          </MutButton>
        </div>
        </form>
      </CardContent>
    </Card>
  );
}
