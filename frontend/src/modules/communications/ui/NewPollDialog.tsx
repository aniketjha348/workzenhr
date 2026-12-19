"use client";

// Polls - "New poll" dialog with an options editor (polls:manage). Client
// validation mirrors the server rules in
// `/api/v1/tenant/polls`. Split from `polls-bits.tsx` per plan section 6 (Wave 4).
import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { AudienceTargetDTO } from "@/modules/communications/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { cn } from "@/shared/utils/cn";
import { AudiencePicker } from "./AudiencePicker";

// ---------- New poll dialog (polls:manage) ----------

const MAX_CLOSE_DAYS = 30;

export function NewPollDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const [question, setQuestion] = useState("");
  const [description, setDescription] = useState("");
  const [options, setOptions] = useState<string[]>(["", ""]);
  const [audience, setAudience] = useState("ALL");
  const [departmentId, setDepartmentId] = useState("");
  const [audienceTargets, setAudienceTargets] = useState<AudienceTargetDTO[]>([]);
  const [anonymous, setAnonymous] = useState(false);
  const [closesAt, setClosesAt] = useState("");
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 30_000);
    return () => clearInterval(timer);
  }, []);

  const departmentsQ = useQuery({
    queryKey: ["departments"],
    queryFn: ({ signal }) =>
      api.get<{ departments: { id: string; name: string }[] }>("/api/v1/tenant/organization", signal),
    enabled: hasPerm(permissions, "org:read"),
  });

  // Client-side mirrors of the server's zod rules.
  const trimmed = options.map((o) => o.trim());
  const questionValid = question.trim().length >= 5 && question.trim().length <= 160;
  const optionsValid =
    trimmed.length >= 2 &&
    trimmed.length <= 6 &&
    trimmed.every((o) => o.length >= 1 && o.length <= 80) &&
    new Set(trimmed.map((o) => o.toLowerCase())).size === trimmed.length;
  const closesMs = closesAt ? new Date(closesAt).getTime() : null;
  const closesValid =
    closesMs !== null && !Number.isNaN(closesMs) && closesMs > now && closesMs <= now + MAX_CLOSE_DAYS * 86400000;
  const valid =
    questionValid &&
    optionsValid &&
    (audience === "ALL" ||
      (audience === "DEPARTMENT" && !!departmentId) ||
      (audience === "CUSTOM" && audienceTargets.length > 0)) &&
    (!closesAt || closesValid);

  let optionsHint: string | null = null;
  if (trimmed.some((o) => o.length === 0)) optionsHint = "Every option needs a label.";
  else if (!optionsValid) optionsHint = "Options must be unique (2-6).";

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/polls", {
        question: question.trim(),
        ...(description.trim() ? { description: description.trim() } : {}),
        options: trimmed,
        audience,
        ...(audience === "DEPARTMENT" && departmentId ? { departmentId } : {}),
        ...(audience === "CUSTOM" ? { audienceTargets } : {}),
        anonymous,
        ...(closesAt ? { closesAt: new Date(closesAt).toISOString() } : {}),
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["polls"] });
      toast.success("Poll created.", { description: "It is live for the selected audience." });
      onOpenChange(false);
      setQuestion("");
      setDescription("");
      setOptions(["", ""]);
      setAudience("ALL");
      setDepartmentId("");
      setAudienceTargets([]);
      setAnonymous(false);
      setClosesAt("");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>New poll</DialogTitle>
          <DialogDescription>
            A single-question poll with 2-6 options. Results update live as votes come in.
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="poll-question">
              Question <span className="text-danger">*</span>
            </Label>
            <Input
              id="poll-question"
              value={question}
              maxLength={160}
              onChange={(e) => setQuestion(e.target.value)}
              placeholder="e.g. Which day works best for the quarterly all-hands?"
            />
            <p className={cn("text-xs text-muted-foreground", question.trim().length > 0 && !questionValid && "text-warning-foreground dark:text-warning")}>
              {question.trim().length}/160{question.trim().length > 0 && question.trim().length < 5 ? " · at least 5 characters" : ""}
            </p>
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="poll-description">Description (optional)</Label>
            <Textarea
              id="poll-description"
              value={description}
              maxLength={500}
              rows={2}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Add context for the question, if helpful."
            />
          </div>

          <div className="space-y-1.5">
            <Label>Options</Label>
            <div className="space-y-2">
              {options.map((opt, i) => (
                <div key={i} className="flex items-center gap-2">
                  <Input
                    value={opt}
                    maxLength={80}
                    onChange={(e) => setOptions((prev) => prev.map((o, j) => (j === i ? e.target.value : o)))}
                    placeholder={`Option ${i + 1}`}
                    aria-label={`Option ${i + 1}`}
                  />
                  <Button
                    type="button"
                    variant="ghost"
                    size="icon"
                    className="h-9 w-9 shrink-0 text-muted-foreground hover:text-danger"
                    disabled={options.length <= 2}
                    onClick={() => setOptions((prev) => prev.filter((_, j) => j !== i))}
                    aria-label={`Remove option ${i + 1}`}
                  >
                    <X className="h-4 w-4" aria-hidden="true" />
                  </Button>
                </div>
              ))}
            </div>
            <div className="flex items-center justify-between gap-2">
              {options.length < 6 ? (
                <Button type="button" variant="outline" size="sm" onClick={() => setOptions((prev) => [...prev, ""])}>
                  <Plus className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Add option
                </Button>
              ) : (
                <span className="text-xs text-muted-foreground">Up to 6 options.</span>
              )}
              {optionsHint && <p className="text-xs text-warning-foreground dark:text-warning">{optionsHint}</p>}
            </div>
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label className="text-xs text-muted-foreground">Audience</Label>
              <Select value={audience} onValueChange={setAudience}>
                <SelectTrigger className="w-full">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="ALL">Everyone</SelectItem>
                  <SelectItem value="DEPARTMENT">Department</SelectItem>
                  <SelectItem value="CUSTOM">Custom</SelectItem>
                </SelectContent>
              </Select>
            </div>
            {audience === "DEPARTMENT" && (
              <div className="space-y-1.5">
                <Label className="text-xs text-muted-foreground">Department</Label>
                {departmentsQ.isLoading ? (
                  <Select value={departmentId} onValueChange={setDepartmentId} disabled>
                    <SelectTrigger className="w-full">
                      <SelectValue placeholder="Loading departments…" />
                    </SelectTrigger>
                  </Select>
                ) : departmentsQ.isError ? (
                  <div className="space-y-1.5" role="alert">
                    <p className="text-xs text-destructive">Could not load departments.</p>
                    <Select value={departmentId} onValueChange={setDepartmentId} disabled>
                      <SelectTrigger className="w-full">
                        <SelectValue placeholder="Select department" />
                      </SelectTrigger>
                    </Select>
                    <Button variant="outline" size="sm" onClick={() => departmentsQ.refetch()}>Try again</Button>
                  </div>
                ) : (departmentsQ.data?.departments ?? []).length === 0 ? (
                  <p className="text-sm text-muted-foreground">No departments available. Department-targeted polls cannot be created.</p>
                ) : (
                  <Select value={departmentId} onValueChange={setDepartmentId}>
                    <SelectTrigger className="w-full">
                      <SelectValue placeholder="Select department" />
                    </SelectTrigger>
                    <SelectContent>
                      {(departmentsQ.data?.departments ?? []).map((d) => (
                        <SelectItem key={d.id} value={d.id}>
                          {d.name}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                )}
              </div>
            )}
          </div>

          {audience === "CUSTOM" && (
            <AudiencePicker
              value={audienceTargets}
              onChange={setAudienceTargets}
              idPrefix="poll-audience"
            />
          )}

          <div className="space-y-1.5">
            <Label htmlFor="poll-closes-at" className="text-xs text-muted-foreground">
              Closes at (optional, max {MAX_CLOSE_DAYS} days)
            </Label>
            <Input
              id="poll-closes-at"
              type="datetime-local"
              value={closesAt}
              onChange={(e) => setClosesAt(e.target.value)}
            />
            {closesAt && !closesValid && (
              <p className="text-xs text-warning-foreground dark:text-warning">
                Close date must be in the future and within the next {MAX_CLOSE_DAYS} days.
              </p>
            )}
          </div>

          <div className="flex items-center justify-between gap-3 rounded-lg border px-3 py-2.5">
            <div className="min-w-0">
              <p className="text-sm font-medium">Anonymous responses</p>
              <p className="text-xs text-muted-foreground">
                Votes are never linked to a person — not even in results.
              </p>
            </div>
            <Switch checked={anonymous} onCheckedChange={setAnonymous} aria-label="Anonymous responses" />
          </div>
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={mutation.isPending} disabled={!valid} onClick={() => mutation.mutate()}>
            Create poll
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
