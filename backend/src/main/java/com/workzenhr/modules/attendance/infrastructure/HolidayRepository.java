package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.Holiday;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data repository for {@link Holiday} (TS: holiday.repository.server.ts).
 * Soft-deleted rows are invisible to every query; tenant is mandatory.
 */
public interface HolidayRepository extends JpaRepository<Holiday, String> {

    List<Holiday> findByTenantIdAndDeletedAtIsNullAndDateBetweenOrderByDateAsc(
            String tenantId, LocalDate from, LocalDate to);

    Optional<Holiday> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /**
     * TS duplicate rule: the DB partial unique index is
     * (tenantId, date, name) WHERE deletedAt IS NULL — the same name on the
     * same date duplicates; a different name on the same date does not.
     */
    Optional<Holiday> findByTenantIdAndDateAndNameAndDeletedAtIsNull(
            String tenantId, LocalDate date, String name);
}
