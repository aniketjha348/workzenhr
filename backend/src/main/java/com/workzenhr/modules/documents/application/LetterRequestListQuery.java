package com.workzenhr.modules.documents.application;

/**
 * Port of {@code LetterRequestListQuerySchema}: scope "mine" (default) or
 * "all" (needs letters:manage, otherwise silently scoped to the caller);
 * status PENDING/APPROVED/REJECTED/ISSUED; page &gt;= 1; pageSize 1..100.
 */
public record LetterRequestListQuery(String scope, String status, Integer page, Integer pageSize) {
}
