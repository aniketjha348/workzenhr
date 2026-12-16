package com.workzenhr.modules.communications.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.communications.application.CreateHelpdeskTicketRequest;
import com.workzenhr.modules.communications.application.HelpdeskActionRequest;
import com.workzenhr.modules.communications.application.HelpdeskActorContext;
import com.workzenhr.modules.communications.application.HelpdeskTicketService;
import com.workzenhr.modules.communications.application.TicketListResponse;
import com.workzenhr.modules.communications.application.TicketResponse;
import jakarta.validation.Valid;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Real paths from TS {@code src/app/api/v1/tenant/helpdesk/**} (thin stubs
 * re-exporting {@code modules/communications/api/helpdesk/**}). Delegates
 * only; helpdesk:request / helpdesk:manage permission gates, the
 * employee-profile guard and maintenance checks from the TS routes are TODOs
 * for the auth integration. Actor identity is currently read from placeholder
 * X-* headers and must be replaced by the session context when the auth
 * module lands - do not trust these headers in prod.
 */
@RestController
@RequestMapping("/api/v1/tenant/helpdesk")
public class HelpdeskController {

    private final HelpdeskTicketService helpdeskTicketService;
    private final CurrentUserProvider currentUserProvider;

    public HelpdeskController(HelpdeskTicketService helpdeskTicketService, CurrentUserProvider currentUserProvider) {
        this.helpdeskTicketService = helpdeskTicketService;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/helpdesk?scope=&amp;status=&amp;page=&amp;pageSize= (TS: HelpdeskListQuerySchema). */
    @GetMapping
    public ApiResponse<TicketListResponse> listHelpdeskTickets(
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        return ApiResponse.ok(helpdeskTicketService.listHelpdeskTickets(
                context(),
                scope, status, page, pageSize));
    }

    /** POST /api/v1/tenant/helpdesk - TS requires helpdesk:request + employee profile; returns 201. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TicketResponse> createHelpdeskTicket(
            @Valid @RequestBody CreateHelpdeskTicketRequest request) {
        currentUserProvider.requireTenantUser("helpdesk:request");
        return ApiResponse.ok(helpdeskTicketService.createHelpdeskTicket(
                context(), request));
    }

    /** PATCH /api/v1/tenant/helpdesk/{id} - lifecycle action assign|start|resolve|close|reopen. */
    @PatchMapping("/{id}")
    public ApiResponse<TicketResponse> patchHelpdeskTicket(
            @PathVariable String id,
            @Valid @RequestBody HelpdeskActionRequest request) {
        currentUserProvider.requireTenantUser("helpdesk:manage");
        return ApiResponse.ok(helpdeskTicketService.patchHelpdeskTicket(
                context(), id, request));
    }

    private HelpdeskActorContext context() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return new HelpdeskActorContext(actor.tenantId(),
                actor.email(),
                actor.role(),
                actor.userId(),
                actor.employeeId(),
                actor.permissions() == null ? java.util.List.of() : actor.permissions());
    }
}
