package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * HR-admin access trail across the whole register (issue #116): "who viewed
 * what". Backed by the append-only {@code document_access_log}, so entries
 * can never be edited or deleted. Requires {@code documents:write} or
 * {@code documents:read_all}.
 */
public interface DocumentAccessTrailService {

    DocumentAccessTrailPageResponse search(DocumentActorContext ctx, DocumentAccessTrailQuery query);
}
