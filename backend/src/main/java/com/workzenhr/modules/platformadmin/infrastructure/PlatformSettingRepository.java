package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.PlatformSetting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/** Spring Data port of the PlatformSetting access in {@code platform-settings.server.ts}. */
public interface PlatformSettingRepository extends JpaRepository<PlatformSetting, String> {

    Optional<PlatformSetting> findByKey(String key);

    boolean existsByKey(String key);

    void deleteByKey(String key);
}
