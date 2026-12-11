package com.workzenhr.modules.notifications.infrastructure;

import com.workzenhr.modules.notifications.domain.Notification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, String> {

    List<Notification> findByTenantIdAndUserIdOrderByCreatedAtDesc(
            String tenantId, String userId, Pageable pageable);

    List<Notification> findByTenantIdAndUserIdAndReadAtIsNullOrderByCreatedAtDesc(
            String tenantId, String userId, Pageable pageable);

    long countByTenantIdAndUserIdAndReadAtIsNull(String tenantId, String userId);

    long countByTenantIdAndUserId(String tenantId, String userId);

    Optional<Notification> findByIdAndTenantIdAndUserId(String id, String tenantId, String userId);

    /** Bulk form of TS [id]/read update; returns rows actually updated (0 if already read/missing). */
    @Modifying
    @Query("update Notification n set n.readAt = :readAt "
            + "where n.id = :id and n.tenantId = :tenantId and n.userId = :userId and n.readAt is null")
    int markAsRead(@Param("id") String id,
                   @Param("tenantId") String tenantId,
                   @Param("userId") String userId,
                   @Param("readAt") Instant readAt);

    /** Bulk form of TS read-all updateMany; returns updated count. Needs a transaction in the impl. */
    @Modifying
    @Query("update Notification n set n.readAt = :readAt "
            + "where n.tenantId = :tenantId and n.userId = :userId and n.readAt is null")
    int markAllAsRead(@Param("tenantId") String tenantId,
                      @Param("userId") String userId,
                      @Param("readAt") Instant readAt);
}
