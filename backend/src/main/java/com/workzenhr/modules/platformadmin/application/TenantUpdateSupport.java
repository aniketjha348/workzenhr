package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.platformadmin.domain.Tenant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Field-by-field patch application formerly inline in
 * {@code TenantServiceImpl#updateTenant}: applies the non-null patch fields to
 * the (managed) tenant in the original order and returns the changed field
 * names. A new/cleared custom domain never carries the old verified flag over.
 *
 * <p>Plain static helper, no Spring proxy / no {@code @Transactional}: invoked
 * from the facade's transactional update method, so the custom-domain clash
 * check ({@link TenantDomainSupport#assertDomainUsable}) and the caller's
 * save/audit still run inside the caller's transaction.
 */
final class TenantUpdateSupport {

    private TenantUpdateSupport() {
    }

    static List<String> apply(Tenant tenant, String id, UpdateTenantRequestDto body, TenantDomainSupport domainSupport) {
        List<String> changed = new ArrayList<>();
        if (body.name() != null && !body.name().isBlank()) {
            String value = body.name().trim();
            if (!value.equals(tenant.getName())) {
                changed.add("name");
            }
            tenant.setName(value);
        }
        if (body.ownerName() != null && !body.ownerName().isBlank()) {
            String value = body.ownerName().trim();
            if (!value.equals(tenant.getOwnerName())) {
                changed.add("ownerName");
            }
            tenant.setOwnerName(value);
        }
        if (body.ownerEmail() != null && !body.ownerEmail().isBlank()) {
            String value = body.ownerEmail().trim().toLowerCase(Locale.ROOT);
            if (!value.equals(tenant.getOwnerEmail())) {
                changed.add("ownerEmail");
            }
            tenant.setOwnerEmail(value);
        }
        if (body.industry() != null) {
            String value = TenantServiceSupport.blankToNull(body.industry());
            if (!Objects.equals(value, tenant.getIndustry())) {
                changed.add("industry");
            }
            tenant.setIndustry(value);
        }
        if (body.companySize() != null) {
            String value = TenantServiceSupport.blankToNull(body.companySize());
            if (!Objects.equals(value, tenant.getCompanySize())) {
                changed.add("companySize");
            }
            tenant.setCompanySize(value);
        }
        if (body.about() != null) {
            String value = TenantServiceSupport.blankToNull(body.about());
            if (!Objects.equals(value, tenant.getAbout())) {
                changed.add("about");
            }
            tenant.setAbout(value);
        }
        if (body.customDomain() != null) {
            String domain = TenantDomainSupport.normalizeCustomDomain(body.customDomain());
            if (!Objects.equals(domain, tenant.getCustomDomain())) {
                if (domain != null) {
                    domainSupport.assertDomainUsable(domain, id);
                }
                tenant.setCustomDomain(domain);
                // A new (or cleared) domain has never been verified: never carry the old flag over.
                tenant.setDomainVerified(false);
                changed.add("customDomain");
            }
        }
        return changed;
    }
}
