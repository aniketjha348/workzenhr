package com.workzenhr.modules.settings.application;

import com.workzenhr.modules.settings.domain.TenantStatutoryProfile;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantOrganizationData;
import java.util.Locale;

/**
 * Pure mapping between settings patch/entity shapes and DTOs.
 *
 * <p>Extracted from {@link TenantSettingsServiceImpl} without behaviour
 * change: statutory patch application (trimmed, PAN/TAN upper-cased),
 * organization DTO rendering (persisted profile with registry fallback
 * fields), and the statutory DTO. Stateless and non-transactional — the
 * service facade owns repository saves and the transaction, so direct
 * calls here cannot alter transaction semantics.
 */
final class TenantSettingsMapper {

    private TenantSettingsMapper() {
    }

    static void applyStatutoryPatch(TenantStatutoryProfile profile, StatutoryProfilePatchRequest patch) {
        if (patch.legalName() != null) {
            profile.setLegalName(patch.legalName().trim());
        }
        if (patch.pan() != null) {
            profile.setPan(patch.pan().trim().toUpperCase(Locale.ROOT));
        }
        if (patch.tan() != null) {
            profile.setTan(patch.tan().trim().toUpperCase(Locale.ROOT));
        }
        if (patch.addressLine() != null) {
            profile.setAddressLine(patch.addressLine().trim());
        }
        if (patch.city() != null) {
            profile.setCity(patch.city().trim());
        }
        if (patch.state() != null) {
            profile.setState(patch.state().trim());
        }
        if (patch.pincode() != null) {
            profile.setPincode(patch.pincode().trim());
        }
        if (patch.phone() != null) {
            profile.setPhone(patch.phone().trim());
        }
        if (patch.email() != null) {
            profile.setEmail(patch.email().trim());
        }
        if (patch.deductorCategory() != null) {
            profile.setDeductorCategory(patch.deductorCategory().trim());
        }
        if (patch.responsiblePersonName() != null) {
            profile.setResponsiblePersonName(patch.responsiblePersonName().trim());
        }
        if (patch.responsiblePersonDesignation() != null) {
            profile.setResponsiblePersonDesignation(patch.responsiblePersonDesignation().trim());
        }
        if (patch.responsiblePersonPhone() != null) {
            profile.setResponsiblePersonPhone(patch.responsiblePersonPhone().trim());
        }
        if (patch.pfEstablishmentCode() != null) {
            profile.setPfEstablishmentCode(patch.pfEstablishmentCode().trim());
        }
        if (patch.esiEmployerCode() != null) {
            profile.setEsiEmployerCode(patch.esiEmployerCode().trim());
        }
        if (patch.ptRegistrationNumber() != null) {
            profile.setPtRegistrationNumber(patch.ptRegistrationNumber().trim());
        }
    }

    static TenantOrganizationDto toOrganizationDto(
            TenantOrganizationData data, TenantContext tenant) {
        return new TenantOrganizationDto(
                firstNonBlank(data.id(), tenant.tenantId()),
                data.name(),
                firstNonBlank(data.slug(), tenant.slug()),
                data.industry(),
                data.companySize(),
                data.about(),
                data.logoText(),
                data.brandColor(),
                data.weeklyOffDays(),
                firstNonBlank(data.timezone(),
                        tenant.timezone() == null ? null : tenant.timezone().getId()),
                data.leaveYearType(),
                data.leaveYearStartMonth(),
                data.allowCrossYearLeave(),
                data.taxDeclarationLockDayMonth(),
                firstNonBlank(data.status(), tenant.status()),
                data.createdAt());
    }

    private static String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }

    static TenantOrganizationDto toOrganizationDto(TenantContext tenant) {
        // Registry fallback: only registry-carried fields are known; the
        // remaining org fields stay null (no persisted profile read).
        return new TenantOrganizationDto(
                tenant.tenantId(),
                null,
                tenant.slug(),
                null,
                null,
                null,
                null,
                null,
                null,
                tenant.timezone() == null ? null : tenant.timezone().getId(),
                null,
                null,
                null,
                null,
                tenant.status(),
                null);
    }

    static StatutoryProfileDto toStatutoryDto(TenantStatutoryProfile profile) {
        if (profile == null) {
            return new StatutoryProfileDto(null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null);
        }
        return new StatutoryProfileDto(
                profile.getLegalName(),
                profile.getPan(),
                profile.getTan(),
                profile.getAddressLine(),
                profile.getCity(),
                profile.getState(),
                profile.getPincode(),
                profile.getPhone(),
                profile.getEmail(),
                profile.getDeductorCategory(),
                profile.getResponsiblePersonName(),
                profile.getResponsiblePersonDesignation(),
                profile.getResponsiblePersonPhone(),
                profile.getPfEstablishmentCode(),
                profile.getEsiEmployerCode(),
                profile.getPtRegistrationNumber());
    }
}
