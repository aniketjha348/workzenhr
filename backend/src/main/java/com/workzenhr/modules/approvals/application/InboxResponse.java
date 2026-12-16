package com.workzenhr.modules.approvals.application;

import java.util.List;

/** Payload of {@code GET /inbox}. */
public record InboxResponse(List<InboxRow> rows) {
}
