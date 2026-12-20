"use client";

// Helpdesk page — employee support tickets. Everyone lands on "My tickets"
// (raise, track, close, reopen); helpdesk:manage holders additionally get
// the workspace queue ("All tickets") where tickets are assigned, started,
// resolved and closed:
// OPEN → IN_PROGRESS → RESOLVED → CLOSED, with a requester reopen back to OPEN.

import { useCallback, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { LifeBuoy, Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { TicketDTO } from "@/modules/communications/types";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { buildQueryString, useUrlString } from "@/shared/utils/use-url-state.client";
import { navigate, useRoute } from "@/components/layout/router.client";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Button } from "@/components/ui/button";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { HELPDESK_URL } from "./helpdesk-shared";
import { TicketsTab } from "./HelpdeskTicketsTab";
import { NewTicketDialog, type TicketForm } from "./NewTicketDialog";

export default function HelpdeskPage() {
  const permissions = usePermissions();
  const canRequest = hasPerm(permissions, "helpdesk:request");
  const canManage = hasPerm(permissions, "helpdesk:manage");

  // URL-backed tab (URL Batch 2): ?scope=all stripped to the perm-aware
  // default (mine when the user can request, else all). A seeded scope the
  // user cannot see clamps to that default WITHOUT write-back.
  const [scopeParam, setScopeParam] = useUrlString("scope", canRequest ? "mine" : "all");
  const scope: "mine" | "all" =
    scopeParam === "all" && canManage ? "all" : canRequest ? "mine" : "all";

  const qc = useQueryClient();
  const route = useRoute();
  const [raiseOpen, setRaiseOpen] = useState(false);
  // Deep link from the ESS quick action: ?action=new opens the raise dialog.
  const actionParam = route.query.action;
  const effectiveRaiseOpen = raiseOpen || (canRequest && actionParam === "new");
  const handleRaiseOpenChange = useCallback(
    (next: boolean) => {
      setRaiseOpen(next);
      if (!next && actionParam === "new") {
        navigate(`${route.path}${buildQueryString(route.query, { action: undefined })}`, { replace: true });
      }
    },
    [actionParam, route.path, route.query]
  );

  const create = useMutation({
    mutationFn: (form: TicketForm) =>
      api.post<{ ticket: TicketDTO }>(HELPDESK_URL, {
        subject: form.subject.trim(),
        body: form.body.trim(),
        category: form.category,
        priority: form.priority,
      }),
    onSuccess: (d) => {
      toast.success(`Ticket #${d.ticket.code} created.`);
      handleRaiseOpenChange(false);
      void qc.invalidateQueries({ queryKey: ["helpdesk"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  if (!canRequest && !canManage) {
    return (
      <>
        <PageHeader icon={LifeBuoy} animate title="Helpdesk" description="Raise and track support tickets." />
        <RestrictedState what="use the helpdesk" />
      </>
    );
  }

  return (
    <>
      <PageHeader
        title="Helpdesk"
        description={
          canManage ? "Raise requests and work the workspace support queue." : "Raise requests and track their resolution."
        }
        actions={
          canRequest && (
            <Button onClick={() => handleRaiseOpenChange(true)}>
              <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> Raise a ticket
            </Button>
          )
        }
      />
      <Tabs value={scope} onValueChange={(v) => setScopeParam(v)}>
        <TabsList aria-label="Helpdesk views" className="h-auto flex-wrap">
          {canRequest && <TabsTrigger value="mine">My tickets</TabsTrigger>}
          {canManage && <TabsTrigger value="all">All tickets</TabsTrigger>}
        </TabsList>
        {canRequest && (
          <TabsContent value="mine" className="mt-4">
            <TicketsTab scope="mine" onRaise={() => handleRaiseOpenChange(true)} />
          </TabsContent>
        )}
        {canManage && (
          <TabsContent value="all" className="mt-4">
            <TicketsTab scope="all" />
          </TabsContent>
        )}
      </Tabs>

      <NewTicketDialog
        open={effectiveRaiseOpen}
        onOpenChange={handleRaiseOpenChange}
        loading={create.isPending}
        onSave={(form) => create.mutate(form)}
      />
    </>
  );
}
