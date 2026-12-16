package com.workzenhr.modules.assets.infrastructure;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssetCustodyPortAdapterTest {

    @Test
    void countsOpenAssignmentsForTheEmployee() {
        AssetAssignmentRepository repository = mock(AssetAssignmentRepository.class);
        when(repository.countByTenantIdAndEmployeeIdAndReturnedAtIsNull("tenant-1", "emp-1")).thenReturn(3L);
        AssetCustodyPortAdapter adapter = new AssetCustodyPortAdapter(repository);

        assertEquals(3L, adapter.unreturnedAssignmentCount("tenant-1", "emp-1"));
    }

    @Test
    void missingTenantOrEmployeeCountsZeroWithoutAQuery() {
        AssetAssignmentRepository repository = mock(AssetAssignmentRepository.class);
        AssetCustodyPortAdapter adapter = new AssetCustodyPortAdapter(repository);

        assertEquals(0L, adapter.unreturnedAssignmentCount(null, "emp-1"));
        assertEquals(0L, adapter.unreturnedAssignmentCount("tenant-1", null));
        verify(repository, never()).countByTenantIdAndEmployeeIdAndReturnedAtIsNull(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }
}
