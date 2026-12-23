package com.workzenhr.modules.platformadmin.application;

/** Truthful outcome of a console test-send, copied from the {@code MailPort} result. */
public record MailTestResultDto(
        String status,
        String detail) {
}
