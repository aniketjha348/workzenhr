package com.workzenhr.modules.communications.application;

/** TS listHelpdeskTickets stats block: {@code { open, inProgress, resolvedThisMonth, unassigned }}. */
public record TicketStats(
        long open,
        long inProgress,
        long resolvedThisMonth,
        long unassigned) {
}
