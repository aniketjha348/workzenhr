"use client";

// Assign-ticket dialog. Split from `helpdesk-bits.tsx` per plan section 6 (Wave 4);
// renamed AssignDialog -> AssignTicketDialog per the §6 target name.
import { useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/shared/middleware/client-api.client";
import type { TicketDTO } from "@/modules/communications/types";
import type { TenantUserDTO } from "@/modules/platform-admin/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";

// ---------- Assign ----------

interface MembersPayload {
  members: TenantUserDTO[];
}

// The workspace has no dedicated member-list endpoint; /roles returns every
// active member but only for roles:manage holders — when the caller cannot
// read it, fall back to a plain email input (the server validates the
// address belongs to an active TenantUser).
export function AssignTicketDialog({
  ticket,
  loading,
  onClose,
  onConfirm,
}: {
  ticket: TicketDTO | null;
  loading: boolean;
  onClose: () => void;
  onConfirm: (email: string) => void;
}) {
  const [email, setEmail] = useState("");
  const [pick, setPick] = useState("");
  const [lastKey, setLastKey] = useState<string | null>(null);
  const key = ticket?.id ?? null;
  if (key !== lastKey) {
    setLastKey(key);
    setEmail("");
    setPick(ticket?.assigneeEmail ?? "");
  }

  const members = useQuery({
    queryKey: ["helpdesk", "member-options"],
    queryFn: () => api.get<MembersPayload>("/api/v1/tenant/roles"),
    enabled: Boolean(ticket),
    placeholderData: keepPreviousData,
    retry: false,
    staleTime: 60_000,
  });

  if (!ticket) return null;

  const options = (members.data?.members ?? []).filter((m) => m.status !== "DISABLED");
  const value = members.data ? pick.trim() : email.trim();
  const valid = value.length > 3 && value.includes("@");

  return (
    <Dialog open onOpenChange={(o) => !o && !loading && onClose()}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Assign ticket #{ticket.code}</DialogTitle>
          <DialogDescription>
            {ticket.subject} · raised by {ticket.requesterName}
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-1.5">
          <Label htmlFor="ticket-assignee">Assignee</Label>
          {members.isLoading ? (
            <Skeleton className="h-9 w-full" />
          ) : members.data ? (
            <Select value={pick} onValueChange={setPick}>
              <SelectTrigger id="ticket-assignee" className="w-full">
                <SelectValue placeholder="Pick a workspace member" />
              </SelectTrigger>
              <SelectContent>
                {options.map((m) => (
                  <SelectItem key={m.id} value={m.email}>
                    {m.employeeName ? `${m.employeeName} · ${m.email}` : m.email}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          ) : (
            <>
              {members.isError && (
                <p className="text-xs text-destructive">
                  Couldn&apos;t load the member list.{" "}
                  <button type="button" className="underline" onClick={() => members.refetch()}>Try again</button>
                </p>
              )}
              <Input
                id="ticket-assignee"
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="member@company.com"
              />
              <p className="text-xs text-muted-foreground">
                Enter the email of an active workspace member — it is validated on submit.
              </p>
            </>
          )}
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onConfirm(value)}>
            {ticket.assigneeEmail ? "Reassign" : "Assign"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
