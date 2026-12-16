package com.workzenhr.modules.communications.application;

/** TS ackAnnouncement return shape: {@code { ackCount }}. */
public record AckResponse(
        long ackCount) {
}
