package com.workzenhr.modules.communications.application;

/**
 * Helpdesk domain operations - interface mirroring
 * services/helpdesk.service.server.ts (helpdesk-query / helpdesk-create /
 * helpdesk-lifecycle; implementation is a later wave). List scope mine/all
 * with status filter, pagination and stats; PATCH drives the ticket
 * lifecycle assign/start/resolve/close/reopen with state-machine guards.
 */
public interface HelpdeskTicketService {

    /** GET /helpdesk - scope=mine (own) or scope=all (helpdesk:manage queue), optional status filter. Defaults: page 1, pageSize 20. */
    TicketListResponse listHelpdeskTickets(HelpdeskActorContext ctx, String scope, String status, Integer page, Integer pageSize);

    /** Single ticket readable by its requester, its assignee or a helpdesk:manage holder; other-tenant (or unknown) ids are not found. */
    TicketResponse getHelpdeskTicket(HelpdeskActorContext ctx, String id);

    /** POST /helpdesk - raise a ticket for the logged-in employee (helpdesk:request, employee profile mandatory); notifies helpdesk:manage holders. */
    TicketResponse createHelpdeskTicket(HelpdeskActorContext ctx, CreateHelpdeskTicketRequest request);

    /** PATCH /helpdesk/{id} - lifecycle action assign|start|resolve|close|reopen; every action audited. */
    TicketResponse patchHelpdeskTicket(HelpdeskActorContext ctx, String id, HelpdeskActionRequest request);
}
