package com.workzenhr.modules.lifecycle.infrastructure;

import com.workzenhr.modules.lifecycle.domain.OfferLetter;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Offers: tenant-scoped register reads (soft-deleted excluded). */
public interface OfferLetterRepository extends JpaRepository<OfferLetter, String> {

    List<OfferLetter> findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, Pageable pageable);

    Optional<OfferLetter> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);
}
