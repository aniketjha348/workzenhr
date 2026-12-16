package com.workzenhr.modules.billing.infrastructure;

import com.workzenhr.modules.billing.domain.Plan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Spring Data port of {@code repositories/plan.repository.server.ts}. */
public interface PlanRepository extends JpaRepository<Plan, String> {

    Optional<Plan> findByKey(String key);

    boolean existsByKey(String key);

    /** Platform catalog: every plan (incl. inactive), sortOrder then key. */
    List<Plan> findAllByOrderBySortOrderAscKeyAsc();

    /** Public catalog: active plans only, sortOrder. */
    List<Plan> findAllByIsActiveTrueOrderBySortOrderAsc();

    /**
     * Atomic version bump (TS Prisma {@code { increment: 1 }}): the plan
     * version identifies the terms a subscription snapshot was taken from,
     * so concurrent edits must never both claim version N+1.
     */
    @Modifying
    @Query("UPDATE Plan p SET p.version = p.version + 1 WHERE p.id = :id")
    int incrementVersion(@Param("id") String id);
}
