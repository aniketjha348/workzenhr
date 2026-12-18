package com.workzenhr.modules.platformadmin.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** SEC-02: the tenant feature-override foundation port reads only the tenant row's JSON column. */
class TenantFeatureOverridePortAdapterTest {

    private TenantRepository tenantRepository;
    private TenantFeatureOverridePortAdapter adapter;

    @BeforeEach
    void setUp() {
        tenantRepository = mock(TenantRepository.class);
        adapter = new TenantFeatureOverridePortAdapter(tenantRepository);
    }

    @Test
    void returnsParsedOverridesForTheTenant() {
        when(tenantRepository.findFeatureOverridesById("t1"))
                .thenReturn(Optional.of("{\"attendance\":false}"));

        assertThat(adapter.overrides("t1")).containsExactly(Map.entry("attendance", false));
    }

    @Test
    void unknownTenantOrNullColumnHasNoOverrides() {
        when(tenantRepository.findFeatureOverridesById("t1")).thenReturn(Optional.empty());
        when(tenantRepository.findFeatureOverridesById("t2")).thenReturn(Optional.of(""));

        assertThat(adapter.overrides("t1")).isEmpty();
        assertThat(adapter.overrides("t2")).isEmpty();
    }

    @Test
    void malformedStoredJsonHasNoOverrides() {
        when(tenantRepository.findFeatureOverridesById("t1")).thenReturn(Optional.of("{oops"));

        assertThat(adapter.overrides("t1")).isEmpty();
    }

    @Test
    void blankTenantNeverQueriesTheDatabase() {
        assertThat(adapter.overrides(" ")).isEmpty();
        assertThat(adapter.overrides(null)).isEmpty();

        verify(tenantRepository, never()).findFeatureOverridesById(any());
    }
}
