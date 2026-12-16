package com.workzenhr.modules.attendance.application;

/** Soft-delete payload used by shift/holiday DELETE routes: {@code { ok: true }}. */
public record DeleteResponse(boolean ok) {
}
