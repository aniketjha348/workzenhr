package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.PlatformRoleTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PlatformRoleTemplateRepository extends JpaRepository<PlatformRoleTemplate, String> {
    List<PlatformRoleTemplate> findAllByOrderByIsSystemDescNameAsc();
    boolean existsBySlug(String slug);
}
