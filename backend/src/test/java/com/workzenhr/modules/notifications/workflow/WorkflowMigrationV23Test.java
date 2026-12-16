package com.workzenhr.modules.notifications.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Offline sanity pin for the V23 migration text (the live-DB proof stays with
 * the integrator's opt-in SchemaMigrationVerificationTest, same as V12–V17).
 * Pins the exact lowercase {@code create table} shapes SchemaBaselineTest
 * scans for, the execution-status CHECK, the composite FK and the RLS/grants
 * block.
 */
class WorkflowMigrationV23Test {

    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V23__workflow_rules.sql");

    @Test
    void v23CreatesBothTablesWithRlsCompositeFkAndGrants() throws IOException {
        assertThat(MIGRATION).exists();
        String sql = Files.readString(MIGRATION).toLowerCase(Locale.ROOT);

        assertThat(sql).contains("create table workflow_rule (");
        assertThat(sql).contains("create table workflow_execution (");
        assertThat(sql).contains("conditions_json text");
        assertThat(sql).contains("actions_json    text         not null");
        assertThat(sql).contains("is_enabled      boolean      not null default true");
        assertThat(sql).contains("'evaluated', 'skipped_no_match', 'actions_done', 'partial_failure'");
        assertThat(sql).contains("fk_workflow_execution_rule_tenant");
        assertThat(sql).contains("foreign key (tenant_id, rule_id) references workflow_rule (tenant_id, id)");
        assertThat(sql).contains("alter table workflow_rule force row level security");
        assertThat(sql).contains("alter table workflow_execution force row level security");
        assertThat(sql).contains("grant select, insert, update, delete on workflow_rule to workzenhr_app");
        assertThat(sql).contains("grant select, insert, update, delete on workflow_execution to workzenhr_platform");
        assertThat(sql).contains("deleted_at      timestamptz");
    }
}
