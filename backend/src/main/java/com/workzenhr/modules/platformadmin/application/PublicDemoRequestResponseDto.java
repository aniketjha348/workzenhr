package com.workzenhr.modules.platformadmin.application;

/**
 * TS public-route return shape {@code { ok: true }} or
 * {@code { ok: true, throttled: true }} (honeypot/rate-limit are answered
 * indistinguishably). {@code throttled} is null when not throttled.
 */
public record PublicDemoRequestResponseDto(boolean ok, Boolean throttled) {
}
