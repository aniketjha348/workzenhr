-- Document access trail: record the actor's email, not just the login id.
--
-- The trail row carried only user_id (a tenant_user id), so the access-log
-- screen could not tell an HR admin *who* downloaded a confidential document
-- without a cross-module member lookup. The email is already on the session
-- and is what the tenant audit log stores, so it is captured at write time.
-- Legacy rows keep NULL and the UI falls back to a short member id.

ALTER TABLE document_access_log ADD COLUMN IF NOT EXISTS actor_email varchar(255);
