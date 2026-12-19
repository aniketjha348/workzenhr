package com.workzenhr.modules.communications.infrastructure;

import com.workzenhr.modules.communications.domain.EngagementSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Tenant engagement settings keyed by tenant id. */
@Repository
public interface EngagementSettingRepository extends JpaRepository<EngagementSetting, String> {
}
