package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.domain.LetterTemplate;
import com.workzenhr.platform.tenant.LetterTemplateSnapshotPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** LetterTemplateSnapshotPort adapter: tenant-scoped snapshot, empty (never null) on miss. */
class LetterTemplateSnapshotAdapterTest {

    private LetterTemplateRepository templateRepository;
    private LetterTemplateSnapshotAdapter adapter;

    @BeforeEach
    void setUp() {
        templateRepository = mock(LetterTemplateRepository.class);
        adapter = new LetterTemplateSnapshotAdapter(templateRepository);
    }

    private static LetterTemplate template(String id, String tenantId) {
        LetterTemplate t = new LetterTemplate();
        t.setId(id);
        t.setTenantId(tenantId);
        t.setName("Offer Letter");
        t.setKind("CUSTOM");
        t.setBody("Dear {{candidateName}}, welcome to {{companyName}}.");
        t.setRequiresApproval(true);
        t.setActive(true);
        return t;
    }

    @Test
    void hitReturnsSnapshotVerbatimAndQueriesByIdThenTenant() {
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1"))
                .thenReturn(Optional.of(template("tpl-1", "tenant-1")));

        Optional<LetterTemplateSnapshotPort.LetterTemplateSnapshot> snapshot =
                adapter.findSnapshot("tenant-1", "tpl-1");

        assertNotNull(snapshot);
        assertTrue(snapshot.isPresent());
        assertEquals("tpl-1", snapshot.get().templateId());
        assertEquals("Offer Letter", snapshot.get().name());
        assertEquals("CUSTOM", snapshot.get().kind());
        assertEquals("Dear {{candidateName}}, welcome to {{companyName}}.", snapshot.get().body());
        // Port is (tenantId, templateId); the repository finder is (id, tenantId).
        verify(templateRepository).findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-1");
    }

    @Test
    void missReturnsEmptyNeverNull() {
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-404", "tenant-1"))
                .thenReturn(Optional.empty());

        Optional<LetterTemplateSnapshotPort.LetterTemplateSnapshot> snapshot =
                adapter.findSnapshot("tenant-1", "tpl-404");

        assertNotNull(snapshot);
        assertTrue(snapshot.isEmpty());
    }

    @Test
    void foreignTenantTemplateIsEmptyBecauseQueryIsTenantScoped() {
        when(templateRepository.findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-2"))
                .thenReturn(Optional.empty());

        assertTrue(adapter.findSnapshot("tenant-2", "tpl-1").isEmpty());
        verify(templateRepository).findByIdAndTenantIdAndDeletedAtIsNull("tpl-1", "tenant-2");
    }

    @Test
    void blankIdsReturnEmptyWithoutTouchingRepository() {
        assertTrue(adapter.findSnapshot(null, "tpl-1").isEmpty());
        assertTrue(adapter.findSnapshot(" ", "tpl-1").isEmpty());
        assertTrue(adapter.findSnapshot("tenant-1", null).isEmpty());
        assertTrue(adapter.findSnapshot("tenant-1", "  ").isEmpty());
        verifyNoInteractions(templateRepository);
    }
}
