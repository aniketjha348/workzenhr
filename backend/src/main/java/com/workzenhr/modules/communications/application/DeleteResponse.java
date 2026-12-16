package com.workzenhr.modules.communications.application;

/** TS soft-delete return shape: {@code { ok: true }} (announcements and polls). */
public record DeleteResponse(
        boolean ok) {
}
