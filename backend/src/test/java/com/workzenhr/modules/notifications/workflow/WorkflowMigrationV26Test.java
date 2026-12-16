package com.workzenhr.modules.notifications.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Offline sanity pin for the V26 migration text (the live-DB proof stays with
 * the integrator's opt-in schema verification, same as V23). Pins the queue
 * table, the status CHECK, both version columns, RLS FORCE and grants.
 */
class WorkflowMigrationV26Test {

    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V26__workflow_async.sql");

    @Test
    void v26AddsQueueTableAndVersionColumnsWithRlsAndGrants() throws IOException {
        assertThat(MIGRATION).exists();
        String sql = Files.readString(MIGRATION).toLowerCase(Locale.ROOT);

        assertThat(sql).contains("alter table workflow_rule");
        assertThat(sql).contains("add column version_no integer not null default 1");
        assertThat(sql).contains("alter table workflow_execution");
        assertThat(sql).contains("add column rule_version_no integer");
        assertThat(sql).contains("create table workflow_event_queue (");
        assertThat(sql).contains("payload_json  text");
        assertThat(sql).contains("check (status in ('pending', 'processing', 'done', 'failed'))");
        assertThat(sql).contains("attempts      integer");
        assertThat(sql).contains("last_error    text");
        assertThat(sql).contains("processed_at  timestamptz");
        assertThat(sql).contains(
                "on workflow_event_queue (tenant_id, status, created_at)");
        assertThat(sql).contains("alter table workflow_event_queue force row level security");
        assertThat(sql).contains("create policy rls_workflow_event_queue on workflow_event_queue");
        assertThat(sql).contains(
                "grant select, insert, update, delete on workflow_event_queue to workzenhr_app");
        assertThat(sql).contains(
                "grant select, insert, update, delete on workflow_event_queue to workzenhr_platform");
    }
}
