// Workflow rule conditions/actions serialization (V23, WorkflowJsonSupport
// contract). Pure functions and row types only — the dialog owns the UI.
//
// conditions_json: null/blank = match-all, else an array of flat predicates
// [{"field","op","value"} | {"field","op":"in","values":[...]}] with ops
// equals / notEquals / in (AND semantics; scalar values only).
// actions_json: a non-empty array of EMAIL | WEBHOOK | NOTIFY | FIELD_UPDATE
// objects. Unrecognized params are preserved verbatim through `extra`.
import type { WorkflowRuleDTO } from "@/modules/notifications/types";

export type ConditionOp = "equals" | "notEquals" | "in";
export type NotifyTargetMode = "permission" | "userId" | "employeeId" | "payload";

let seq = 0;
const nid = () => `wf-${++seq}-${Date.now().toString(36)}`;

// --------------------------------------------------------------- conditions

export interface ConditionRow {
  id: string;
  field: string;
  op: ConditionOp;
  /** Single value text, or comma-separated list text when op is "in". */
  value: string;
}

export const emptyConditionRow = (): ConditionRow => ({ id: nid(), field: "", op: "equals", value: "" });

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
export function parseConditions(json: string | null | undefined): { rows: ConditionRow[]; raw: string | null } {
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
export function serializeConditions(rows: ConditionRow[]): string | null {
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

export interface ActionRow {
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

export const emptyActionRow = (type: string = "EMAIL"): ActionRow => ({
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

export function parseActions(json: string): ActionRow[] {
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

export function serializeAction(row: ActionRow): Record<string, unknown> {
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

// --------------------------------------------------------------------- form

export interface RuleForm {
  name: string;
  eventType: string;
  enabled: boolean;
  conditions: ConditionRow[];
  /** Non-null only in raw-JSON fallback mode (unparseable stored conditions). */
  rawConditions: string | null;
  actions: ActionRow[];
}

export function seedForm(initial: WorkflowRuleDTO | null): RuleForm {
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
