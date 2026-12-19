package com.workzenhr.modules.communications.application;

/** One upcoming birthday or work-anniversary card on the feed. */
public record FeedGreetingDTO(
        String employeeId,
        String name,
        String type,
        String date,
        int count,
        boolean today) {
}
