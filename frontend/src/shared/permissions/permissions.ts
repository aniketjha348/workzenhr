// WorkZen HR — Role-Based Access Control.
// Pure, client-safe data: shared by API guards (server) and the UI (nav filtering, restricted views).
// Enforcement ALWAYS happens server-side; the client mirrors are for UX only.

export * from "./permission-catalog";
export * from "./tenant-roles";
export * from "./platform-roles";
