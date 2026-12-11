package com.workzenhr.modules.notifications.infrastructure;

import com.workzenhr.modules.notifications.domain.NotificationPreference;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, String> {

    Optional<NotificationPreference> findByTenantIdAndUserId(String tenantId, String userId);

    Optional<NotificationPreference> findByUserId(String userId);

    /** Used by the (future) delivery processor to filter muted users for a kind. */
    List<NotificationPreference> findByTenantIdAndUserIdIn(String tenantId, Collection<String> userIds);
}
