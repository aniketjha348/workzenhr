package com.workzenhr.modules.communications.application;

/** TS create/patch/vote poll return shape: {@code { poll }}. */
public record PollResponse(
        PollDTO poll) {
}
