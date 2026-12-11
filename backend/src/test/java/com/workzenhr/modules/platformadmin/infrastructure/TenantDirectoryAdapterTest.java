package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.platform.tenant.TenantDirectoryEntry;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TenantDirectoryAdapterTest {

    private static Tenant tenant(String id, String name) {
        Tenant tenant = new Tenant();
        tenant.setId(id);
        tenant.setName(name);
        tenant.setSlug(name.toLowerCase().replace(' ', '-'));
        tenant.setLogoText("AC");
        tenant.setBrandColor("#059669");
        return tenant;
    }

    @Test
    void findByIdMapsDisplayFactsOnly() {
        TenantRepository repository = mock(TenantRepository.class);
        when(repository.findById("tenant-1")).thenReturn(Optional.of(tenant("tenant-1", "Acme Corp")));
        TenantDirectoryAdapter adapter = new TenantDirectoryAdapter(repository);

        TenantDirectoryEntry entry = adapter.findById("tenant-1").orElseThrow();

        assertEquals("tenant-1", entry.id());
        assertEquals("Acme Corp", entry.name());
        assertEquals("acme-corp", entry.slug());
        assertEquals("AC", entry.logoText());
        assertEquals("#059669", entry.brandColor());
    }

    @Test
    void findByIdWithBlankIdReturnsEmptyWithoutQuery() {
        TenantRepository repository = mock(TenantRepository.class);
        TenantDirectoryAdapter adapter = new TenantDirectoryAdapter(repository);

        assertTrue(adapter.findById(" ").isEmpty());
        assertTrue(adapter.findById(null).isEmpty());
        verify(repository, never()).findById(any());
    }

    @Test
    void findByIdsMapsEveryTenantAndSkipsNulls() {
        TenantRepository repository = mock(TenantRepository.class);
        when(repository.findAllById(List.of("t1", "t2")))
                .thenReturn(List.of(tenant("t1", "One"), tenant("t2", "Two")));
        TenantDirectoryAdapter adapter = new TenantDirectoryAdapter(repository);

        List<TenantDirectoryEntry> entries = adapter.findByIds(List.of("t1", "t2"));

        assertEquals(2, entries.size());
        assertEquals("One", entries.get(0).name());
        assertEquals("Two", entries.get(1).name());
        assertTrue(adapter.findByIds(List.of()).isEmpty());
        assertTrue(adapter.findByIds(null).isEmpty());
    }

    @Test
    void nameSearchExcludesDeletedTenantsAndCapsTheLimit() {
        TenantRepository repository = mock(TenantRepository.class);
        Page<Tenant> page = new PageImpl<>(List.of(tenant("t1", "Acme Corp")),
                PageRequest.of(0, 500), 1);
        when(repository.findByNameContainingIgnoreCaseAndStatusNot(eq("acme"), eq("DELETED"), any(Pageable.class)))
                .thenReturn(page);
        TenantDirectoryAdapter adapter = new TenantDirectoryAdapter(repository);

        List<String> ids = adapter.findIdsByNameContains("acme", 10_000);

        assertEquals(List.of("t1"), ids);
        verify(repository).findByNameContainingIgnoreCaseAndStatusNot(
                eq("acme"), eq("DELETED"), eq(PageRequest.of(0, 500)));
    }

    @Test
    void blankSearchNeverRunsTheQuery() {
        TenantRepository repository = mock(TenantRepository.class);
        TenantDirectoryAdapter adapter = new TenantDirectoryAdapter(repository);

        assertFalse(!adapter.findIdsByNameContains("  ", 10).isEmpty());
        verify(repository, never())
                .findByNameContainingIgnoreCaseAndStatusNot(any(), any(), any());
    }
}
