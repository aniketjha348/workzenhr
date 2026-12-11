package com.workzenhr.modules.settings.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.settings.domain.TenantAuditLog;
import com.workzenhr.modules.settings.infrastructure.TenantAuditLogRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class TenantAuditLogServiceImplTest {

    private TenantAuditLogRepository repository;
    private TenantAuditLogServiceImpl service;

    private static AuditLogActorContext ctx() {
        return new AuditLogActorContext("tenant-1");
    }

    private static TenantAuditLog log(String id, String action, String summary) {
        TenantAuditLog row = new TenantAuditLog(id, "tenant-1", "hr@example.com", action, summary);
        row.setActorRole("HR_ADMIN");
        row.setEntityType("TENANT");
        row.setEntityId("tenant-1");
        row.setCreatedAt(Instant.parse("2026-12-09T10:15:30Z"));
        return row;
    }

    private static Page<TenantAuditLog> page(List<TenantAuditLog> content, int page, int size, long total) {
        return new PageImpl<>(content, PageRequest.of(page, size), total);
    }

    @BeforeEach
    void setUp() {
        repository = mock(TenantAuditLogRepository.class);
        service = new TenantAuditLogServiceImpl(repository);
    }

    @Test
    void listWithoutSearchDelegatesTenantScopedNewestFirstPage() {
        when(repository.findByTenantId(eq("tenant-1"), any(Pageable.class)))
                .thenReturn(page(List.of(log("a2", "settings.updated", "Updated."), log("a1", "leave.approved", "Approved.")), 0, 20, 2));

        AuditLogListDto response = service.listTenantAuditLogs(ctx(), new AuditLogListQuery(null, 1, 20));

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByTenantId(eq("tenant-1"), pageableCaptor.capture());
        verify(repository, never()).searchByTenantId(any(), any(), any());
        Pageable pageable = pageableCaptor.getValue();
        assertEquals(0, pageable.getPageNumber());
        assertEquals(20, pageable.getPageSize());
        assertEquals(Sort.Direction.DESC, pageable.getSort().getOrderFor("createdAt").getDirection());

        assertEquals(2, response.rows().size());
        assertEquals("a2", response.rows().get(0).id());
        assertEquals("HR_ADMIN", response.rows().get(0).actorRole());
        assertEquals("TENANT", response.rows().get(0).entityType());
        assertEquals(Instant.parse("2026-12-09T10:15:30Z"), response.rows().get(0).createdAt());
        assertEquals(2, response.total());
        assertEquals(1, response.page());
        assertEquals(20, response.pageSize());
    }

    @Test
    void listWithSearchDelegatesCaseInsensitiveSearchTrimmed() {
        when(repository.searchByTenantId(eq("tenant-1"), eq("Settings"), any(Pageable.class)))
                .thenReturn(page(List.of(log("a2", "settings.updated", "Updated.")), 1, 15, 16));

        AuditLogListDto response =
                service.listTenantAuditLogs(ctx(), new AuditLogListQuery("  Settings  ", 2, 15));

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).searchByTenantId(eq("tenant-1"), eq("Settings"), pageableCaptor.capture());
        verify(repository, never()).findByTenantId(any(), any());
        assertEquals(1, pageableCaptor.getValue().getPageNumber());
        assertEquals(15, pageableCaptor.getValue().getPageSize());
        assertEquals(2, response.page());
        assertEquals(15, response.pageSize());
        assertEquals(16, response.total());
        assertEquals("settings.updated", response.rows().get(0).action());
    }

    @Test
    void listWithBlankSearchUsesPlainTenantPage() {
        when(repository.findByTenantId(eq("tenant-1"), any(Pageable.class)))
                .thenReturn(page(List.of(), 0, 20, 0));

        AuditLogListDto response =
                service.listTenantAuditLogs(ctx(), new AuditLogListQuery("   ", 1, 20));

        verify(repository).findByTenantId(eq("tenant-1"), any(Pageable.class));
        verify(repository, never()).searchByTenantId(any(), any(), any());
        assertEquals(0, response.total());
        assertEquals(0, response.rows().size());
    }

    @Test
    void listClampsPagingToTsSchemaBounds() {
        when(repository.findByTenantId(eq("tenant-1"), any(Pageable.class)))
                .thenReturn(page(List.of(), 0, 100, 0));

        AuditLogListDto response = service.listTenantAuditLogs(ctx(), new AuditLogListQuery(null, 0, 500));

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByTenantId(eq("tenant-1"), pageableCaptor.capture());
        assertEquals(0, pageableCaptor.getValue().getPageNumber());
        assertEquals(100, pageableCaptor.getValue().getPageSize());
        assertEquals(1, response.page());
        assertEquals(100, response.pageSize());
    }

    @Test
    void listNonPositivePageSizeDefaultsToTwenty() {
        when(repository.findByTenantId(eq("tenant-1"), any(Pageable.class)))
                .thenReturn(page(List.of(), 0, 20, 0));

        AuditLogListDto response = service.listTenantAuditLogs(ctx(), new AuditLogListQuery(null, 1, 0));

        assertEquals(20, response.pageSize());
        assertEquals(1, response.page());
    }

    @Test
    void missingTenantRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listTenantAuditLogs(new AuditLogActorContext(null), new AuditLogListQuery(null, 1, 20)));

        assertEquals("VALIDATION_FAILED", ex.errorCode());
        assertEquals(400, ex.status());
        verify(repository, never()).findByTenantId(any(), any());
        verify(repository, never()).searchByTenantId(any(), any(), any());
    }
}
