package com.workzenhr.modules.notifications.application;

/** TS read-all returns {@code { ok: true, updated: count }}. */
public record MarkAllReadResult(boolean ok, long updated) {
}
