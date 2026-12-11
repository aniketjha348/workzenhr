package com.workzenhr.modules.payroll.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.payroll.infrastructure.PayslipRepository;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Per-source arrears deferral (S5, {@code payroll_arrears_deferral}, V27):
 * a deferral row postpones ONE source payslip's arrears until
 * {@code deferred_until_year/month}. Boundary semantics are exact: the
 * source is skipped while the payout period is strictly BEFORE
 * {@code deferred_until}, and is eligible when the payout period is AT or
 * AFTER {@code deferred_until} (the stored period is the first eligible
 * payout period, inclusive). When an eligible source actually enrolls and
 * its lines persist ({@link PayrollArrearsAssembler#persistArrearsLines}),
 * the deferral row is deleted in the same transaction (consumed -- it must
 * not re-apply if the payout run is later reversed, because reverse already
 * deletes the run's arrears lines and the source then re-enrolls
 * immediately). A deferred source whose recomputed delta is zero persists
 * no lines and is NOT consumed (it simply re-derives zero next run).
 * Deleting a deferral ({@code DELETE}, revert) re-enables enrollment at the
 * next payout immediately. Re-posting a deferral for a source that already
 * has one UPSERTS (same row id, new until/reason/actor, {@code updated_at}
 * bumped) rather than conflicting -- there is at most one active deferral
 * per source by the V27 unique key. Deferral is keyed by source payslip, so
 * it composes with the cross-FY lookback unchanged: a previous-FY source
 * deferred until a current-FY period skips every payout before that
 * period and enrolls at/after it. Deferral storage is JDBC-backed (no JPA
 * entity in this slice); when no store is wired (legacy unit-test
 * constructors) enrollment behaves exactly as before S5 and the deferral
 * API refuses with 501.
 *
 * <p>The facade keeps the public deferral API (and its {@code @Transactional}
 * boundaries) and delegates the mechanics here; the {@code ArrearsDeferral}
 * record and {@code DeferralStore} port stay nested in the facade because
 * they are part of its published/package contract.</p>
 */
class ArrearsDeferralSupport {

    private final PayrollArrearsAssembler.DeferralStore deferralStore;
    private final PayslipRepository payslipRepository;

    ArrearsDeferralSupport(PayrollArrearsAssembler.DeferralStore deferralStore,
                           PayslipRepository payslipRepository) {
        this.deferralStore = deferralStore;
        this.payslipRepository = payslipRepository;
    }

    /**
     * Postpones one source payslip's arrears until the given payout period
     * (inclusive-eligible: enrollment resumes when payout period &gt;=
     * deferred-until). UPSERT semantics: a second deferral for the same
     * source replaces until/reason/actor on the SAME row id (the V27
     * unique key admits only one active deferral per source). The source
     * must exist in this tenant -- a foreign/unknown payslip is a 404,
     * never a leak of another tenant's row (the lookup is tenant-scoped).
     */
    PayrollArrearsAssembler.ArrearsDeferral deferSource(String tenantId, String actorEmail,
                                                        String sourcePayslipId,
                                                        Integer deferredUntilYear,
                                                        Integer deferredUntilMonth,
                                                        String reason) {
        String tenant = PayrollMapper.tenant(tenantId);
        requireDeferralStore();
        String source = PayrollMapper.trimToNull(sourcePayslipId);
        if (source == null) {
            throw PayrollMapper.invalid("sourcePayslipId is required.");
        }
        if (deferredUntilYear == null || deferredUntilYear < 2000 || deferredUntilYear > 2100) {
            throw PayrollMapper.invalid("deferredUntilYear must be between 2000 and 2100.");
        }
        if (deferredUntilMonth == null || deferredUntilMonth < 1 || deferredUntilMonth > 12) {
            throw PayrollMapper.invalid("deferredUntilMonth must be between 1 and 12.");
        }
        if (payslipRepository == null) {
            throw new BusinessException(ErrorCodes.INTERNAL_ERROR, 501,
                    "Arrears deferral storage is not configured.");
        }
        if (payslipRepository.findByTenantIdAndId(tenant, source).isEmpty()) {
            throw PayrollMapper.notFound("Source payslip");
        }
        return deferralStore.upsert(tenant, source, deferredUntilYear, deferredUntilMonth,
                reason == null ? "" : reason.trim(), PayrollMapper.trimToNull(actorEmail));
    }

    /**
     * Lists deferrals for the tenant, optionally narrowed to one source
     * payslip (null/blank = every active deferral in the tenant). Read
     * path of the deferral API; tenant-scoped throughout.
     */
    List<PayrollArrearsAssembler.ArrearsDeferral> listDeferral(String tenantId, String sourcePayslipId) {
        String tenant = PayrollMapper.tenant(tenantId);
        requireDeferralStore();
        return deferralStore.findByTenant(tenant, PayrollMapper.trimToNull(sourcePayslipId));
    }

    /**
     * Reverts (deletes) one deferral by row id, re-enabling enrollment of
     * its source at the next payout immediately. Returns the deleted row;
     * an unknown/foreign id is a 404. A deferral already consumed by
     * enrollment no longer exists, so reverting it after the fact is also
     * a 404 (the arrears lines are the audit trail by then).
     */
    PayrollArrearsAssembler.ArrearsDeferral deleteDeferral(String tenantId, String deferralId) {
        String tenant = PayrollMapper.tenant(tenantId);
        requireDeferralStore();
        String id = PayrollMapper.trimToNull(deferralId);
        if (id == null) {
            throw PayrollMapper.invalid("Deferral id is required.");
        }
        return deferralStore.deleteById(tenant, id)
                .orElseThrow(() -> PayrollMapper.notFound("Arrears deferral"));
    }

    /**
     * Active-deferral gate: true while the payout period is strictly
     * before the deferral's until-period. At/after the until-period the
     * source enrolls (and the row is consumed at persist time).
     */
    boolean isDeferred(String tenant, String sourcePayslipId, int payoutYear, int payoutMonth) {
        if (deferralStore == null || sourcePayslipId == null) {
            return false;
        }
        return deferralStore.findBySource(tenant, sourcePayslipId)
                .filter(d -> d.deferredUntilYear() != null && d.deferredUntilMonth() != null)
                .filter(d -> ArrearsAdjustmentSupport.isBefore(payoutYear, payoutMonth,
                        d.deferredUntilYear(), d.deferredUntilMonth()))
                .isPresent();
    }

    /**
     * Consumes the deferral of a source whose arrears lines were just
     * persisted (same transaction as the saves). No store = nothing to do
     * (pre-S5 wiring).
     */
    void consumeDeferral(String tenant, String sourcePayslipId) {
        if (deferralStore != null) {
            deferralStore.deleteBySource(tenant, sourcePayslipId);
        }
    }

    private void requireDeferralStore() {
        if (deferralStore == null) {
            throw new BusinessException(ErrorCodes.INTERNAL_ERROR, 501,
                    "Arrears deferrals are not configured in this wiring.");
        }
    }

    /** JDBC deferral store (V27 {@code payroll_arrears_deferral}; RLS tenant policy applies). */
    static final class JdbcDeferralStore implements PayrollArrearsAssembler.DeferralStore {

        private static final String COLUMNS = "id, tenant_id, source_payslip_id, "
                + "deferred_until_year, deferred_until_month, reason, created_by, "
                + "created_at, updated_at";

        private static final org.springframework.jdbc.core.RowMapper<PayrollArrearsAssembler.ArrearsDeferral> MAPPER =
                (rs, rowNum) -> new PayrollArrearsAssembler.ArrearsDeferral(
                        rs.getString("id"), rs.getString("tenant_id"), rs.getString("source_payslip_id"),
                        rs.getInt("deferred_until_year"), rs.getInt("deferred_until_month"),
                        rs.getString("reason"), rs.getString("created_by"),
                        toLocalDateTime(rs.getTimestamp("created_at")),
                        toLocalDateTime(rs.getTimestamp("updated_at")));

        private final JdbcTemplate jdbc;

        JdbcDeferralStore(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @Override
        public Optional<PayrollArrearsAssembler.ArrearsDeferral> findBySource(String tenant, String sourcePayslipId) {
            List<PayrollArrearsAssembler.ArrearsDeferral> rows = jdbc.query(
                    "select " + COLUMNS + " from payroll_arrears_deferral "
                            + "where tenant_id = ? and source_payslip_id = ?",
                    MAPPER, tenant, sourcePayslipId);
            return rows == null || rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
        }

        @Override
        public List<PayrollArrearsAssembler.ArrearsDeferral> findByTenant(String tenant, String sourcePayslipIdOrNull) {
            List<PayrollArrearsAssembler.ArrearsDeferral> rows = sourcePayslipIdOrNull == null
                    ? jdbc.query("select " + COLUMNS + " from payroll_arrears_deferral "
                            + "where tenant_id = ? order by deferred_until_year, deferred_until_month",
                            MAPPER, tenant)
                    : jdbc.query("select " + COLUMNS + " from payroll_arrears_deferral "
                            + "where tenant_id = ? and source_payslip_id = ? "
                            + "order by deferred_until_year, deferred_until_month",
                            MAPPER, tenant, sourcePayslipIdOrNull);
            return rows == null ? List.of() : rows;
        }

        @Override
        public PayrollArrearsAssembler.ArrearsDeferral upsert(String tenant, String sourcePayslipId,
                                                              int year, int month,
                                                              String reason, String createdBy) {
            List<PayrollArrearsAssembler.ArrearsDeferral> rows = jdbc.query(
                    "insert into payroll_arrears_deferral (id, tenant_id, source_payslip_id, "
                            + "deferred_until_year, deferred_until_month, reason, created_by, "
                            + "created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, now(), now()) "
                            + "on conflict (tenant_id, source_payslip_id) do update set "
                            + "deferred_until_year = excluded.deferred_until_year, "
                            + "deferred_until_month = excluded.deferred_until_month, "
                            + "reason = excluded.reason, created_by = excluded.created_by, "
                            + "updated_at = now() "
                            + "returning " + COLUMNS,
                    MAPPER, UUID.randomUUID().toString(), tenant, sourcePayslipId, year, month,
                    reason, createdBy);
            if (rows == null || rows.isEmpty()) {
                throw new BusinessException(ErrorCodes.INTERNAL_ERROR, 500,
                        "Could not persist the arrears deferral.");
            }
            return rows.get(0);
        }

        @Override
        public Optional<PayrollArrearsAssembler.ArrearsDeferral> deleteById(String tenant, String id) {
            Optional<PayrollArrearsAssembler.ArrearsDeferral> existing = jdbc.query(
                    "select " + COLUMNS + " from payroll_arrears_deferral "
                            + "where tenant_id = ? and id = ?",
                    MAPPER, tenant, id).stream().findFirst();
            if (existing.isEmpty()) {
                return Optional.empty();
            }
            jdbc.update("delete from payroll_arrears_deferral where tenant_id = ? and id = ?",
                    tenant, id);
            return existing;
        }

        @Override
        public boolean deleteBySource(String tenant, String sourcePayslipId) {
            return jdbc.update("delete from payroll_arrears_deferral "
                    + "where tenant_id = ? and source_payslip_id = ?", tenant, sourcePayslipId) > 0;
        }

        private static LocalDateTime toLocalDateTime(Timestamp ts) {
            return ts == null ? null : ts.toLocalDateTime();
        }
    }
}
