package com.workzenhr.modules.lifecycle.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.workzenhr.common.BusinessException;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Onboarding checklist: the DTO is the OWNER tenant-setup checklist, so the
 * only item computable inside this module is {@code profile} (industry +
 * about from the context). Cross-module count items stay {@code done=null}
 * (unknown/deferred) — counts are asserted against that contract.
 */
class OnboardingServiceImplTest {

    private final OnboardingServiceImpl service = new OnboardingServiceImpl();

    private static OnboardingChecklistItemDto item(OnboardingChecklistDto dto, String key) {
        return dto.items().stream().filter(i -> key.equals(i.key())).findFirst().orElseThrow();
    }

    @Test
    void profileItemDoneWhenIndustryAndAboutPresent() {
        OnboardingChecklistDto dto = service.getOnboardingChecklist(
                new OnboardingContext("tenant-1", "IT Services", "We build HR software", "OWNER"));

        assertEquals(6, dto.total());
        assertEquals(1, dto.done());
        assertTrue(item(dto, "profile").done());
        // Cross-module count items deferred as unknown (null), not faked false.
        for (String key : List.of("departments", "employees", "leaveTypes", "payrollRule", "locations")) {
            assertNull(item(dto, key).done(), key);
        }
    }

    @Test
    void profileItemNotDoneWhenIndustryOrAboutMissing() {
        OnboardingChecklistDto dto = service.getOnboardingChecklist(
                new OnboardingContext("tenant-1", "IT Services", null, "OWNER"));

        assertEquals(Boolean.FALSE, item(dto, "profile").done());
        assertEquals(0, dto.done());
        assertEquals(6, dto.total());
    }

    @Test
    void countsReaderTurnsChecklistItemsIntoRealDoneFlags() {
        OnboardingServiceImpl withCounts = new OnboardingServiceImpl();
        withCounts.setCountsReader(tenantId -> {
            assertEquals("tenant-1", tenantId);
            return new OnboardingCountsReader.SetupCounts(2, 10, 3, 0, 1);
        });

        OnboardingChecklistDto dto = withCounts.getOnboardingChecklist(
                new OnboardingContext("tenant-1", "IT", "About", "OWNER"));

        assertEquals(Boolean.TRUE, item(dto, "profile").done());
        assertEquals(Boolean.TRUE, item(dto, "departments").done());
        assertEquals(Boolean.TRUE, item(dto, "employees").done());
        assertEquals(Boolean.TRUE, item(dto, "leaveTypes").done());
        assertEquals(Boolean.FALSE, item(dto, "payrollRule").done());
        assertEquals(Boolean.TRUE, item(dto, "locations").done());
        assertEquals(5, dto.done());
        assertEquals(6, dto.total());
    }

    @Test
    void failingCountsReaderKeepsItemsUnknownInsteadOfFabricating() {
        OnboardingServiceImpl withCounts = new OnboardingServiceImpl();
        withCounts.setCountsReader(tenantId -> {
            throw new IllegalStateException("db hiccup");
        });

        OnboardingChecklistDto dto = withCounts.getOnboardingChecklist(
                new OnboardingContext("tenant-1", "IT", "About", "OWNER"));

        assertNull(item(dto, "departments").done());
        assertEquals(1, dto.done());
    }

    @Test
    void nonOwnerRoleRejected() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.getOnboardingChecklist(
                new OnboardingContext("tenant-1", "IT", "About", "HR_ADMIN")));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
    }

    @Test
    void nullRoleIsRejectedNotTreatedAsOwner() {
        // SEC-02: the OWNER gate must fail closed when the session role is
        // absent (TenantUser.role is nullable in the entity mapping).
        BusinessException ex = assertThrows(BusinessException.class, () -> service.getOnboardingChecklist(
                new OnboardingContext("tenant-1", "IT", "About", null)));
        assertEquals("FORBIDDEN", ex.errorCode());
        assertEquals(403, ex.status());
    }
}
