package com.workzenhr.modules.documents.application;

/**
 * Employee self-service vault (issue #116): everything the employee owns or
 * signed, re-downloadable anytime. Read-only and scoped to the caller's own
 * employee profile — no permission beyond a tenant session is required.
 */
public interface EmployeeDocumentVaultService {

    EmployeeDocumentVaultDTO vault(DocumentActorContext ctx);
}
