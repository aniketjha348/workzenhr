// Notifications module DTOs (split from `@/lib/types` per plan §6 — the
// `Notification` section moves here verbatim; `@/lib/types` is not edited in
// this wave and its copy is deleted when the types split lands in W23).

export interface NotificationDTO {
  id: string;
  title: string;
  body: string | null;
  kind: string;
  link: string | null;
  readAt: string | null;
  createdAt: string;
}

// Workflow automations (V23, R5) — mirrors backend
// modules/notifications/workflow/application/{WorkflowRuleView,
// WorkflowExecutionView,UpsertWorkflowRuleRequest}.java. conditionsJson /
// actionsJson are stored JSON TEXT (nullable conditions = match-all);
// shapes are enforced by WorkflowJsonSupport on the server and built by
// WorkflowRuleDialog on the client.
export interface WorkflowRuleDTO {
  id: string;
  name: string;
  eventType: string;
  conditionsJson: string | null;
  actionsJson: string;
  enabled: boolean;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
}

/** Execution statuses (backend WorkflowExecutionStatus enum). */
export type WorkflowExecutionStatus =
  | "EVALUATED"
  | "SKIPPED_NO_MATCH"
  | "ACTIONS_DONE"
  | "PARTIAL_FAILURE";

export interface WorkflowExecutionDTO {
  id: string;
  ruleId: string;
  eventType: string;
  status: WorkflowExecutionStatus | string;
  payloadJson: string | null;
  detailJson: string | null;
  createdAt: string;
}

export interface UpsertWorkflowRulePayload {
  name: string;
  eventType: string;
  conditionsJson: string | null;
  actionsJson: string;
  enabled: boolean;
}
