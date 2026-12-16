package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.HelpdeskTicket;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data access for {@link HelpdeskTicket} - mirrors helpdesk.repository.server.ts. */
@Repository
public interface HelpdeskTicketRepository extends JpaRepository<HelpdeskTicket, String> {

    Optional<HelpdeskTicket> findByIdAndTenantId(String id, String tenantId);

    /** Highest per-tenant code; the service allocates code+1 in the create transaction. */
    Optional<HelpdeskTicket> findTopByTenantIdOrderByCodeDesc(String tenantId);

    Page<HelpdeskTicket> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);

    Page<HelpdeskTicket> findByTenantIdAndStatusOrderByCreatedAtDesc(String tenantId, String status, Pageable pageable);

    Page<HelpdeskTicket> findByTenantIdAndRequesterEmployeeIdOrderByCreatedAtDesc(
            String tenantId, String requesterEmployeeId, Pageable pageable);

    Page<HelpdeskTicket> findByTenantIdAndRequesterEmployeeIdAndStatusOrderByCreatedAtDesc(
            String tenantId, String requesterEmployeeId, String status, Pageable pageable);

    long countByTenantIdAndStatus(String tenantId, String status);

    /** Confidential tickets in the tenant, so the ordinary queue total can exclude them. */
    long countByTenantIdAndCategory(String tenantId, String category);

    long countByTenantIdAndRequesterEmployeeIdAndStatus(String tenantId, String requesterEmployeeId, String status);

    long countByTenantIdAndStatusAndResolvedAtGreaterThanEqual(String tenantId, String status, Instant resolvedAtFrom);

    long countByTenantIdAndRequesterEmployeeIdAndStatusAndResolvedAtGreaterThanEqual(
            String tenantId, String requesterEmployeeId, String status, Instant resolvedAtFrom);

    long countByTenantIdAndStatusAndAssigneeUserIdIsNull(String tenantId, String status);

    long countByTenantIdAndRequesterEmployeeIdAndStatusAndAssigneeUserIdIsNull(
            String tenantId, String requesterEmployeeId, String status);
}
