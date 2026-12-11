"use client";

// Workflow automations (V23) — create/edit dialog for one rule. Conditions
// serialize to the backend conditions_json contract (WorkflowJsonSupport):
// null/blank = match-all, else an array of flat predicates
// [{"field","op","value"} | {"field","op":"in","values":[...]}] with ops
// equals / notEquals / in (AND semantics; scalar values only). Actions
// serialize to actions_json: a non-empty array of EMAIL | WEBHOOK | NOTIFY |
// FIELD_UPDATE objects (WorkflowJsonSupport.ACTION_TYPES). FIELD_UPDATE sets
// one allowlisted org field (departmentId / designationId / managerId /
// locationId — EmployeeFieldUpdatePort.ALLOWED_FIELDS) to a new raw id;
// employeeId defaults to the payload employeeId and blank values are
// rejected. String params support ${field} substitution from the event
// payload at evaluation time.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Plus, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { Field } from "@/components/shared/Field";
import { MutButton } from "@/components/shared/MutButton";
import { api } from "@/shared/middleware/client-api.client";
import type { UpsertWorkflowRulePayload, WorkflowRuleDTO } from "@/modules/notifications/types";

export const WORKFLOWS_URL = "/api/v1/tenant/notifications/workflows";
export const WORKFLOWS_KEY = ["notifications", "workflows"] as const;
export const WORKFLOW_EXECUTIONS_KEY = ["notifications", "workflow-executions"] as const;

const EVENT_SUGGESTIONS = ["leave.decided", "payroll.run.paid", "employee.created"] as const;
const EVENT_TYPE_RE = /^[a-zA-Z][a-zA-Z0-9_\-.]*$/;
const ACTION_TYPES = ["EMAIL", "WEBHOOK", "NOTIFY", "FIELD_UPDATE"] as const;
type ActionType = (typeof ACTION_TYPES)[number];
/** Canonical ids from backend EmployeeFieldUpdatePort.ALLOWED_FIELDS. */
const FIELD_UPDATE_FIELDS = ["departmentId", "designationId", "managerId", "locationId"] as const;
const FIELD_UPDATE_FIELD_OPTIONS: { value: string; label: string }[] = [
  { value: "departmentId", label: "Department" },
  { value: "designationId", label: "Designation" },
  { value: "managerId", label: "Manager" },
  { value: "locationId", label: "Location" },
];
type ConditionOp = "equals" | "notEquals" | "in";
type NotifyTargetMode = "permission" | "userId" | "employeeId" | "payload";

let seq = 0;
const nid = () => `wf-${++seq}-${Date.now().toString(36)}`;

// --------------------------------------------------------------- conditions

interface ConditionRow {
  id: string;
  field: string;
  op: ConditionOp;
  /** Single value text, or comma-separated list text when op is "in". */
  value: string;
}

const emptyConditionRow = (): ConditionRow => ({ id: nid(), field: "", op: "equals", value: "" });

function scalarToText(v: unknown): string {
  if (v === null || v === undefined) return "";
  if (typeof v === "boolean") return v ? "true" : "false";
  return String(v);
}

/** "true"/numbers become JSON booleans/numbers; everything else stays text.
 *  Safe either way: the backend compares scalars across number/boolean/string. */
function coerceScalar(text: string): string | number | boolean {
  const t = text.trim();
  if (/^(true|false)$/i.test(t)) return t.toLowerCase() === "true";
  if (/^-?\d+(\.\d+)?$/.test(t)) {
    const n = Number(t);
    if (Number.isFinite(n)) return n;
  }
  return t;
}

function normalizeOp(raw: unknown): ConditionOp {
  const n = String(raw ?? "").trim().toLowerCase().replace(/[_-]/g, "");
  if (n === "notequals" || n === "neq") return "notEquals";
  if (n === "in") return "in";
  return "equals";
}

function predicateToRow(node: Record<string, unknown>, shorthandField?: string): ConditionRow {
  const field = shorthandField ?? String(node.field ?? "");
  const op = normalizeOp(node.op);
  if (op === "in") {
    const list = Array.isArray(node.values) ? node.values : Array.isArray(node.value) ? node.value : [];
    return { id: nid(), field, op, value: list.map(scalarToText).join(", ") };
  }
  const single = Array.isArray(node.value) ? node.value[0] : node.value;
  return { id: nid(), field, op, value: scalarToText(single) };
}

/**
 * Parses stored conditions_json in any backend-accepted shape (array of
 * predicates, single predicate object, flat shorthand object). Returns
 * `raw` non-null when the stored text cannot be mapped to rows, so the
 * dialog can offer a raw-JSON fallback instead of silently dropping it.
 */
function parseConditions(json: string | null | undefined): { rows: ConditionRow[]; raw: string | null } {
  if (!json || !json.trim()) return { rows: [], raw: null };
  try {
    const root: unknown = JSON.parse(json);
    if (Array.isArray(root)) {
      return { rows: root.map((n) => predicateToRow(n as Record<string, unknown>)), raw: null };
    }
    if (root && typeof root === "object") {
      const obj = root as Record<string, unknown>;
      if ("field" in obj) return { rows: [predicateToRow(obj)], raw: null };
      const rows = Object.entries(obj).map(([key, v]) => {
        if (v && typeof v === "object" && !Array.isArray(v) && "op" in (v as object)) {
          return predicateToRow(v as Record<string, unknown>, key);
        }
        return { id: nid(), field: key, op: "equals" as ConditionOp, value: scalarToText(v) };
      });
      return { rows, raw: null };
    }
    return { rows: [], raw: json };
  } catch {
    return { rows: [], raw: json };
  }
}

/** Serializes rows to conditions_json (null = match-all). */
function serializeConditions(rows: ConditionRow[]): string | null {
  const active = rows.filter((r) => r.field.trim() || r.value.trim());
  if (active.length === 0) return null;
  const out = active.map((r) => {
    if (r.op === "in") {
      const values = r.value.split(",").map((s) => s.trim()).filter(Boolean).map(coerceScalar);
      return { field: r.field.trim(), op: "in", values };
    }
    return { field: r.field.trim(), op: r.op, value: coerceScalar(r.value) };
  });
  return JSON.stringify(out);
}

// ------------------------------------------------------------------- actions

interface ActionRow {
  id: string;
  type: string;
  // EMAIL
  to: string;
  subject: string;
  // WEBHOOK
  eventType: string;
  // NOTIFY (body shared with EMAIL textBody)
  targetMode: NotifyTargetMode;
  target: string;
  title: string;
  body: string;
  kind: string;
  link: string;
  // FIELD_UPDATE — employeeId blank = payload employeeId (engine default).
  updateEmployeeId: string;
  updateField: string;
  updateValue: string;
  /** Unrecognized params preserved verbatim (e.g. EMAIL htmlBody/category). */
  extra: Record<string, unknown>;
}

const emptyActionRow = (type: ActionType = "EMAIL"): ActionRow => ({
  id: nid(), type, to: "", subject: "", eventType: "",
  targetMode: "payload", target: "", title: "", body: "", kind: "", link: "",
  updateEmployeeId: "", updateField: "departmentId", updateValue: "",
  extra: {},
});

const textOf = (rec: Record<string, unknown>, ...names: string[]): string => {
  for (const n of names) {
    const v = rec[n];
    if (typeof v === "string" && v !== "") return v;
    if (typeof v === "number" || typeof v === "boolean") return String(v);
  }
  return "";
};

function parseActions(json: string): ActionRow[] {
  try {
    const root: unknown = JSON.parse(json);
    if (!Array.isArray(root)) return [];
    return root.map((item) => {
      const rec = (item && typeof item === "object" ? item : {}) as Record<string, unknown>;
      const type = String(rec.type ?? "").trim().toUpperCase();
      const consumed = new Set<string>(["type"]);
      const row = emptyActionRow();
      row.type = type;
      if (type === "EMAIL") {
        ["to", "email", "recipient", "subject", "textBody", "body"].forEach((k) => consumed.add(k));
        row.to = textOf(rec, "to", "email", "recipient");
        row.subject = textOf(rec, "subject");
        row.body = textOf(rec, "textBody", "body");
      } else if (type === "WEBHOOK") {
        ["eventType", "event"].forEach((k) => consumed.add(k));
        row.eventType = textOf(rec, "eventType", "event");
      } else if (type === "NOTIFY") {
        ["permission", "userId", "userRecipient", "employeeId", "employee", "title", "body", "textBody", "kind", "link"]
          .forEach((k) => consumed.add(k));
        const permission = textOf(rec, "permission");
        const userId = textOf(rec, "userId", "userRecipient");
        const employeeId = textOf(rec, "employeeId", "employee");
        if (permission) { row.targetMode = "permission"; row.target = permission; }
        else if (userId) { row.targetMode = "userId"; row.target = userId; }
        else if (employeeId) { row.targetMode = "employeeId"; row.target = employeeId; }
        row.title = textOf(rec, "title");
        row.body = textOf(rec, "body", "textBody");
        row.kind = textOf(rec, "kind");
        row.link = textOf(rec, "link");
      } else if (type === "FIELD_UPDATE") {
        ["employeeId", "employee", "field", "value"].forEach((k) => consumed.add(k));
        row.updateEmployeeId = textOf(rec, "employeeId", "employee");
        const storedField = textOf(rec, "field");
        if (storedField) row.updateField = storedField;
        row.updateValue = textOf(rec, "value");
      }
      row.extra = Object.fromEntries(Object.entries(rec).filter(([k]) => !consumed.has(k)));
      return row;
    });
  } catch {
    return [];
  }
}

function serializeAction(row: ActionRow): Record<string, unknown> {
  const out: Record<string, unknown> = { ...row.extra, type: row.type };
  if (row.type === "EMAIL") {
    out.to = row.to.trim();
    if (row.subject.trim()) out.subject = row.subject.trim();
    if (row.body.trim()) out.textBody = row.body.trim();
  } else if (row.type === "WEBHOOK") {
    if (row.eventType.trim()) out.eventType = row.eventType.trim();
  } else if (row.type === "NOTIFY") {
    if (row.targetMode === "permission" && row.target.trim()) out.permission = row.target.trim();
    if (row.targetMode === "userId" && row.target.trim()) out.userId = row.target.trim();
    if (row.targetMode === "employeeId" && row.target.trim()) out.employeeId = row.target.trim();
    if (row.title.trim()) out.title = row.title.trim();
    if (row.body.trim()) out.body = row.body.trim();
    if (row.kind.trim()) out.kind = row.kind.trim();
    if (row.link.trim()) out.link = row.link.trim();
  } else if (row.type === "FIELD_UPDATE") {
    if (row.updateEmployeeId.trim()) out.employeeId = row.updateEmployeeId.trim();
    if (row.updateField.trim()) out.field = row.updateField.trim();
    if (row.updateValue.trim()) out.value = row.updateValue.trim();
  }
  return out;
}

// --------------------------------------------------------------------- dialog

interface RuleForm {
  name: string;
  eventType: string;
  enabled: boolean;
  conditions: ConditionRow[];
  /** Non-null only in raw-JSON fallback mode (unparseable stored conditions). */
  rawConditions: string | null;
  actions: ActionRow[];
}

function seedForm(initial: WorkflowRuleDTO | null): RuleForm {
  if (!initial) {
    return { name: "", eventType: "", enabled: true, conditions: [], rawConditions: null, actions: [emptyActionRow()] };
  }
  const parsed = parseConditions(initial.conditionsJson);
  return {
    name: initial.name,
    eventType: initial.eventType,
    enabled: initial.enabled,
    conditions: parsed.rows,
    rawConditions: parsed.raw,
    actions: parseActions(initial.actionsJson),
  };
}

const CONDITION_OP_OPTIONS: { value: ConditionOp; label: string }[] = [
  { value: "equals", label: "equals" },
  { value: "notEquals", label: "does not equal" },
  { value: "in", label: "is one of" },
];

const NOTIFY_MODE_OPTIONS: { value: NotifyTargetMode; label: string }[] = [
  { value: "permission", label: "Permission holders" },
  { value: "userId", label: "Specific user" },
  { value: "employeeId", label: "Specific employee" },
  { value: "payload", label: "Employee from event payload" },
];

export function WorkflowRuleDialog({
  open, onOpenChange, initial,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: WorkflowRuleDTO | null;
}) {
  const qc = useQueryClient();
  const [form, setForm] = useState<RuleForm>(() => seedForm(null));
  const seedKey = open ? (initial?.id ?? "new") : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm(seedForm(initial));
  }

  const mutation = useMutation({
    mutationFn: (payload: UpsertWorkflowRulePayload) =>
      initial ? api.put<WorkflowRuleDTO>(`${WORKFLOWS_URL}/${initial.id}`, payload) : api.post<WorkflowRuleDTO>(WORKFLOWS_URL, payload),
    onSuccess: () => {
      toast.success(initial ? "Workflow updated" : "Workflow created");
      void qc.invalidateQueries({ queryKey: WORKFLOWS_KEY });
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const patch = (p: Partial<RuleForm>) => setForm((f) => ({ ...f, ...p }));
  const patchCondition = (id: string, p: Partial<ConditionRow>) =>
    setForm((f) => ({ ...f, conditions: f.conditions.map((r) => (r.id === id ? { ...r, ...p } : r)) }));
  const patchAction = (id: string, p: Partial<ActionRow>) =>
    setForm((f) => ({ ...f, actions: f.actions.map((r) => (r.id === id ? { ...r, ...p } : r)) }));

  function buildPayload(): UpsertWorkflowRulePayload | null {
    const name = form.name.trim();
    if (!name) { toast.error("Rule name is required."); return null; }
    if (name.length > 255) { toast.error("Rule name must be at most 255 characters."); return null; }
    const eventType = form.eventType.trim();
    if (!eventType || eventType.length > 128 || !EVENT_TYPE_RE.test(eventType)) {
      toast.error("Event type must look like leave.decided (letters, digits, _, -, .).");
      return null;
    }
    let conditionsJson: string | null;
    if (form.rawConditions !== null) {
      const raw = form.rawConditions.trim();
      if (raw) {
        try { JSON.parse(raw); } catch { toast.error("Conditions JSON is not valid JSON."); return null; }
      }
      conditionsJson = raw || null;
    } else {
      for (const r of form.conditions) {
        if (!r.field.trim() && r.value.trim()) { toast.error("Every condition needs a field name."); return null; }
        if (r.field.trim() && r.op === "in" && !r.value.split(",").some((s) => s.trim())) {
          toast.error(`Condition on "${r.field.trim()}" needs at least one value.`); return null;
        }
        if (r.field.trim() && r.op !== "in" && !r.value.trim()) {
          toast.error(`Condition on "${r.field.trim()}" needs a value (leave the row empty to remove it).`); return null;
        }
      }
      conditionsJson = serializeConditions(form.conditions);
    }
    if (form.actions.length === 0) { toast.error("Add at least one action."); return null; }
    for (const a of form.actions) {
      if (!(ACTION_TYPES as readonly string[]).includes(a.type)) {
        toast.error(`Unsupported action type "${a.type || "?"}" — remove it before saving.`); return null;
      }
      if (a.type === "EMAIL" && !a.to.trim()) { toast.error("Email actions need a recipient (to)."); return null; }
      if (a.type === "NOTIFY" && a.targetMode !== "payload" && !a.target.trim()) {
        toast.error("Notification actions need a target (permission, user or employee)."); return null;
      }
      if (a.type === "FIELD_UPDATE") {
        if (!(FIELD_UPDATE_FIELDS as readonly string[]).includes(a.updateField)) {
          toast.error("Field-update actions need an allowed employee field (departmentId, designationId, managerId or locationId).");
          return null;
        }
        if (!a.updateValue.trim()) {
          toast.error("Field-update actions need a value — blank values are rejected.");
          return null;
        }
      }
    }
    return {
      name,
      eventType,
      conditionsJson,
      actionsJson: JSON.stringify(form.actions.map(serializeAction)),
      enabled: form.enabled,
    };
  }

  function submit() {
    const payload = buildPayload();
    if (payload) mutation.mutate(payload);
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{initial ? `Edit ${initial.name}` : "New workflow rule"}</DialogTitle>
          <DialogDescription>
            When an event arrives and every condition matches, the actions run (email, webhook, in-app notification or employee field update).
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Name" required controlId="wf-name">
              <Input id="wf-name" aria-required maxLength={255} value={form.name}
                onChange={(e) => patch({ name: e.target.value })} placeholder="e.g. Notify HR on approved leave" />
            </Field>
            <Field label="Event type" required hint="Dotted event name, e.g. leave.decided" controlId="wf-event">
              <Input id="wf-event" aria-required list="wf-event-suggestions" maxLength={128} value={form.eventType}
                onChange={(e) => patch({ eventType: e.target.value })} placeholder="leave.decided" />
              <datalist id="wf-event-suggestions">
                {EVENT_SUGGESTIONS.map((s) => <option key={s} value={s} />)}
              </datalist>
            </Field>
          </div>

          <label className="flex items-center justify-between gap-2 rounded-md border bg-card px-3 py-2.5">
            <span className="text-sm">
              Enabled
              <span className="block text-xs text-muted-foreground">Disabled rules are not evaluated.</span>
            </span>
            <Switch checked={form.enabled} onCheckedChange={(v) => patch({ enabled: v })} aria-label="Enabled" />
          </label>

          <div className="space-y-3 border-t pt-4">
            <div>
              <h3 className="text-sm font-semibold">Conditions</h3>
              <p className="text-xs text-muted-foreground">
                All conditions must match against the event payload (AND). Leave empty to run on every{" "}
                <span className="font-mono">{form.eventType.trim() || "event"}</span> event. A missing payload field never matches.
              </p>
            </div>
            {form.rawConditions !== null ? (
              <div className="space-y-2">
                <p className="text-xs text-destructive">
                  The stored conditions could not be shown as rows — edit the raw JSON instead (saved verbatim).
                </p>
                <Textarea className="min-h-24 font-mono text-xs" value={form.rawConditions}
                  onChange={(e) => patch({ rawConditions: e.target.value })} aria-label="Conditions JSON" />
                <Button type="button" variant="outline" size="sm" onClick={() => patch({ rawConditions: null, conditions: [] })}>
                  Discard and use condition rows
                </Button>
              </div>
            ) : (
              <>
                {form.conditions.map((row) => (
                  <div key={row.id} className="flex flex-wrap items-end gap-2">
                    <Field label="Field" className="min-w-32 flex-1" controlId={`wf-cond-field-${row.id}`}>
                      <Input id={`wf-cond-field-${row.id}`} value={row.field} placeholder="e.g. status"
                        onChange={(e) => patchCondition(row.id, { field: e.target.value })} />
                    </Field>
                    <Field label="Operator" className="w-40" labelMode="labelledBy" labelId={`wf-cond-op-label-${row.id}`}>
                      {(ids) => (
                        <Select value={row.op} onValueChange={(v) => patchCondition(row.id, { op: v as ConditionOp })}>
                          <SelectTrigger id={`wf-cond-op-${row.id}`} aria-labelledby={ids.labelId} className="w-full">
                            <SelectValue />
                          </SelectTrigger>
                          <SelectContent>
                            {CONDITION_OP_OPTIONS.map((o) => <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>)}
                          </SelectContent>
                        </Select>
                      )}
                    </Field>
                    <Field label={row.op === "in" ? "Values (comma-separated)" : "Value"} className="min-w-32 flex-1" controlId={`wf-cond-value-${row.id}`}>
                      <Input id={`wf-cond-value-${row.id}`} value={row.value}
                        placeholder={row.op === "in" ? "APPROVED, PENDING" : "e.g. APPROVED, 2, true"}
                        onChange={(e) => patchCondition(row.id, { value: e.target.value })} />
                    </Field>
                    <Button type="button" variant="ghost" size="icon" aria-label="Remove condition"
                      onClick={() => patch({ conditions: form.conditions.filter((r) => r.id !== row.id) })}>
                      <Trash2 className="h-4 w-4" />
                    </Button>
                  </div>
                ))}
                <Button type="button" variant="outline" size="sm"
                  onClick={() => patch({ conditions: [...form.conditions, emptyConditionRow()] })}>
                  <Plus className="mr-1.5 h-3.5 w-3.5" /> Add condition
                </Button>
              </>
            )}
          </div>

          <div className="space-y-3 border-t pt-4">
            <div>
              <h3 className="text-sm font-semibold">Actions</h3>
              <p className="text-xs text-muted-foreground">
                Actions run in order; one failing does not stop the others. String fields support{" "}
                <span className="font-mono">{"${field}"}</span> placeholders filled from the event payload
                (e.g. <span className="font-mono">{"${status}"}</span>, <span className="font-mono">{"${employeeId}"}</span>).
              </p>
            </div>
            {form.actions.map((row, index) => (
              <ActionRowEditor
                key={row.id}
                row={row}
                index={index}
                onPatch={(p) => patchAction(row.id, p)}
                onRemove={() => patch({ actions: form.actions.filter((r) => r.id !== row.id) })}
              />
            ))}
            <Button type="button" variant="outline" size="sm"
              onClick={() => patch({ actions: [...form.actions, emptyActionRow()] })}>
              <Plus className="mr-1.5 h-3.5 w-3.5" /> Add action
            </Button>
          </div>
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={mutation.isPending} onClick={submit}>
            {initial ? "Save changes" : "Create rule"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function ActionRowEditor({
  row, index, onPatch, onRemove,
}: {
  row: ActionRow;
  index: number;
  onPatch: (patch: Partial<ActionRow>) => void;
  onRemove: () => void;
}) {
  const typeLabelId = `wf-action-type-label-${row.id}`;
  const known = (ACTION_TYPES as readonly string[]).includes(row.type);
  const updateFieldKnown = (FIELD_UPDATE_FIELDS as readonly string[]).includes(row.updateField);
  return (
    <div className="space-y-3 rounded-md border bg-card p-3">
      <div className="flex items-end gap-2">
        <Field label={`Action ${index + 1}`} className="w-52" labelMode="labelledBy" labelId={typeLabelId}>
          {(ids) => (
            <Select value={row.type} onValueChange={(v) => onPatch({ type: v })}>
              <SelectTrigger id={`wf-action-type-${row.id}`} aria-labelledby={ids.labelId} className="w-full">
                <SelectValue placeholder="Pick an action" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="EMAIL">Send email</SelectItem>
                <SelectItem value="WEBHOOK">Enqueue webhook</SelectItem>
                <SelectItem value="NOTIFY">In-app notification</SelectItem>
                <SelectItem value="FIELD_UPDATE">Update employee field</SelectItem>
                {!known && <SelectItem value={row.type}>{`Unsupported: ${row.type || "(missing)"}`}</SelectItem>}
              </SelectContent>
            </Select>
          )}
        </Field>
        <Button type="button" variant="ghost" size="icon" aria-label="Remove action" className="mb-0.5" onClick={onRemove}>
          <Trash2 className="h-4 w-4" />
        </Button>
      </div>

      {!known && (
        <p className="text-xs text-destructive">
          This stored action type is not supported by the current workflow engine. Remove it before saving.
        </p>
      )}

      {row.type === "EMAIL" && (
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="To" required hint="Supports ${field} placeholders" controlId={`wf-email-to-${row.id}`}>
            <Input id={`wf-email-to-${row.id}`} aria-required value={row.to} placeholder="hr@example.com or ${email}"
              onChange={(e) => onPatch({ to: e.target.value })} />
          </Field>
          <Field label="Subject" hint="Blank = “<event> notification”" controlId={`wf-email-subject-${row.id}`}>
            <Input id={`wf-email-subject-${row.id}`} value={row.subject} placeholder="e.g. Leave ${status}"
              onChange={(e) => onPatch({ subject: e.target.value })} />
          </Field>
          <Field label="Body" className="sm:col-span-2" hint="Blank sends the raw event payload as text" controlId={`wf-email-body-${row.id}`}>
            <Textarea id={`wf-email-body-${row.id}`} className="min-h-16" value={row.body}
              placeholder={"e.g. Leave decided: ${status} for ${employeeId}"}
              onChange={(e) => onPatch({ body: e.target.value })} />
          </Field>
        </div>
      )}

      {row.type === "WEBHOOK" && (
        <Field label="Outbound event name" hint={"Blank enqueues “<event>.outbound” with the original payload. Supports ${field}."} controlId={`wf-hook-event-${row.id}`}>
          <Input id={`wf-hook-event-${row.id}`} value={row.eventType} placeholder="e.g. payroll.run.paid.outbound"
            onChange={(e) => onPatch({ eventType: e.target.value })} />
        </Field>
      )}

      {row.type === "NOTIFY" && (
        <div className="space-y-3">
          <div className="grid gap-3 sm:grid-cols-2">
            <Field labelMode="labelledBy" labelId={`wf-notify-mode-label-${row.id}`}
              label="Notify" hint={row.targetMode === "payload" ? "Uses the payload employeeId" : undefined}>
              {(ids) => (
                <Select value={row.targetMode} onValueChange={(v) => onPatch({ targetMode: v as NotifyTargetMode })}>
                  <SelectTrigger id={`wf-notify-mode-${row.id}`} aria-labelledby={ids.labelId} className="w-full">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    {NOTIFY_MODE_OPTIONS.map((o) => <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>)}
                  </SelectContent>
                </Select>
              )}
            </Field>
            {row.targetMode !== "payload" && (
              <Field
                label={row.targetMode === "permission" ? "Permission" : row.targetMode === "userId" ? "User ID" : "Employee ID"}
                required
                hint={row.targetMode === "permission" ? "e.g. leave:approve" : undefined}
                controlId={`wf-notify-target-${row.id}`}
              >
                <Input id={`wf-notify-target-${row.id}`} aria-required value={row.target}
                  placeholder={row.targetMode === "permission" ? "leave:approve" : row.targetMode === "userId" ? "user id or ${userId}" : "employee id or ${employeeId}"}
                  onChange={(e) => onPatch({ target: e.target.value })} />
              </Field>
            )}
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Title" hint="Blank uses the rule name" controlId={`wf-notify-title-${row.id}`}>
              <Input id={`wf-notify-title-${row.id}`} value={row.title} placeholder="e.g. Leave ${status}"
                onChange={(e) => onPatch({ title: e.target.value })} />
            </Field>
            <Field label="Kind" hint="Blank = SYSTEM" controlId={`wf-notify-kind-${row.id}`}>
              <Input id={`wf-notify-kind-${row.id}`} value={row.kind} placeholder="SYSTEM"
                onChange={(e) => onPatch({ kind: e.target.value })} />
            </Field>
          </div>
          <Field label="Body" controlId={`wf-notify-body-${row.id}`}>
            <Textarea id={`wf-notify-body-${row.id}`} className="min-h-16" value={row.body}
              placeholder="Optional notification body, supports ${field}"
              onChange={(e) => onPatch({ body: e.target.value })} />
          </Field>
          <Field label="Link" hint="Blank = #/app/ess" controlId={`wf-notify-link-${row.id}`}>
            <Input id={`wf-notify-link-${row.id}`} value={row.link} placeholder="#/app/ess"
              onChange={(e) => onPatch({ link: e.target.value })} />
          </Field>
        </div>
      )}

      {row.type === "FIELD_UPDATE" && (
        <div className="space-y-3">
          <div className="grid gap-3 sm:grid-cols-2">
            <Field labelMode="labelledBy" labelId={`wf-field-update-field-label-${row.id}`} label="Employee field">
              {(ids) => (
                <Select value={row.updateField} onValueChange={(v) => onPatch({ updateField: v })}>
                  <SelectTrigger id={`wf-field-update-field-${row.id}`} aria-labelledby={ids.labelId} className="w-full">
                    <SelectValue placeholder="Pick a field" />
                  </SelectTrigger>
                  <SelectContent>
                    {FIELD_UPDATE_FIELD_OPTIONS.map((o) => (
                      <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
                    ))}
                    {!updateFieldKnown && row.updateField && (
                      <SelectItem value={row.updateField}>{`Unsupported: ${row.updateField}`}</SelectItem>
                    )}
                  </SelectContent>
                </Select>
              )}
            </Field>
            <Field
              label="Employee ID"
              hint="Blank uses the employeeId from the event payload. Supports ${field}."
              controlId={`wf-field-update-employee-${row.id}`}
            >
              <Input id={`wf-field-update-employee-${row.id}`} value={row.updateEmployeeId}
                placeholder="employee id or ${employeeId}"
                onChange={(e) => onPatch({ updateEmployeeId: e.target.value })} />
            </Field>
          </div>
          <Field
            label="New value"
            required
            hint="New id for the field — blank values are rejected (they never clear the field). Supports ${field}."
            controlId={`wf-field-update-value-${row.id}`}
          >
            <Input id={`wf-field-update-value-${row.id}`} aria-required value={row.updateValue}
              placeholder="new id or ${departmentId}"
              onChange={(e) => onPatch({ updateValue: e.target.value })} />
          </Field>
          {!updateFieldKnown && (
            <p className="text-xs text-destructive">
              The stored field is not one of the allowed employee fields. Pick an allowed field before saving.
            </p>
          )}
        </div>
      )}

      {Object.keys(row.extra).length > 0 && (
        <p className="text-xs text-muted-foreground">
          Extra stored params are kept as-is: {Object.keys(row.extra).join(", ")}.
        </p>
      )}
    </div>
  );
}
