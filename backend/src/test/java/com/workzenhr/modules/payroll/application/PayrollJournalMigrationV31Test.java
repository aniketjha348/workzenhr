package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Offline sanity pin for the V31 migration text (the live-DB proof stays
 * with the integrator's opt-in schema verification, same as V26). Pins the
 * ALTER-only shape (no new tables, so SchemaBaselineTest's entity scan is
 * unaffected), the composite reversal FK, the dropped V21 unique, and the
 * two partial uniques (one original per run; at most one reversal per
 * original).
 */
class PayrollJournalMigrationV31Test {

    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V31__gl_accrual_reversal.sql");

    @Test
    void v31IsAlterOnlyWithCompositeFkAndPartialUniques() throws IOException {
        assertThat(MIGRATION).exists();
        String sql = Files.readString(MIGRATION).toLowerCase(Locale.ROOT);

        assertThat(sql).doesNotContain("create table");
        assertThat(sql).contains("add column if not exists reverses_journal_id varchar(255)");
        assertThat(sql).contains("fk_payroll_journal_reverses_tenant");
        assertThat(sql).contains(
                "foreign key (tenant_id, reverses_journal_id) references payroll_journal (tenant_id, id)");
        assertThat(sql).contains("chk_payroll_journal_reversal_not_self");
        assertThat(sql).contains("drop index if exists uq_payroll_journal_tenant_run");
        assertThat(sql).contains("create unique index uq_payroll_journal_tenant_run_original");
        assertThat(sql).contains("on payroll_journal (tenant_id, payroll_run_id)");
        assertThat(sql).contains("where reverses_journal_id is null");
        assertThat(sql).contains("create unique index uq_payroll_journal_tenant_reversal");
        assertThat(sql).contains("on payroll_journal (tenant_id, reverses_journal_id)");
        assertThat(sql).contains("where reverses_journal_id is not null");
    }
}
