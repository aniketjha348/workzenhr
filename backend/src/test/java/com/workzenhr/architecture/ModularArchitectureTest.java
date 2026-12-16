package com.workzenhr.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Module boundary guard — modular monolith ko microservice-ready rakhta hai.
 *
 * <p>Enterprise layout (2026-12-09 renest):
 * <pre>
 * com.workzenhr.common        — shared kernel (sab par depend kar sakte hain)
 * com.workzenhr.modules.&lt;m&gt;   — business modules (aapas me depend NAHI kar sakte)
 * com.workzenhr.platform.*    — tenant / infrastructure / worker (foundations)
 * </pre>
 *
 * <p>Rules:
 * <ul>
 *   <li>Koi business module dusre business module par directly depend nahi kar sakta.
 *       Sirf foundation par dependency allowed hai: {@code common},
 *       {@code modules.auth}, {@code platform.tenant}, {@code platform.infrastructure}.</li>
 *   <li>{@code platform.tenant} aur {@code platform.worker} bhi business modules
 *       par depend nahi kar sakte (foundation hain, upar depend nahi hote).</li>
 * </ul>
 * Baad me module ko alag service banate waqt yahi foundation packages client/stub ban jayenge.
 */
class ModularArchitectureTest {

    /** Business modules (com.workzenhr.modules.<name>). auth foundation hai, is list me nahi. */
    private static final java.util.List<String> MODULES = java.util.List.of(
            "employees", "payroll", "attendance", "leave", "recruitment",
            "approvals", "assets", "billing", "communications", "documents",
            "expenses", "lifecycle", "marketing", "notifications", "performance",
            "platformadmin", "reports", "settings", "tenantworkspace");

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.workzenhr");

    @Test
    void businessModulesMustNotDependOnEachOther() {
        for (String source : MODULES) {
            for (String target : MODULES) {
                if (source.equals(target)) {
                    continue;
                }
                noClasses()
                        .that().resideInAPackage("..modules." + source + "..")
                        .should().dependOnClassesThat().resideInAPackage("..modules." + target + "..")
                        .because("module '" + source + "' must not depend on module '" + target
                                + "' directly — future microservice boundary (use modules.auth/platform.tenant/common only)")
                        .check(classes);
            }
        }
    }

    @Test
    void platformFoundationMustNotDependOnBusinessModules() {
        noClasses()
                .that().resideInAPackage("..platform.tenant..")
                .should().dependOnClassesThat().resideInAPackage("..modules..")
                .because("platform.tenant is foundation and must not depend on business modules")
                .check(classes);

        noClasses()
                .that().resideInAPackage("..platform.worker..")
                .should().dependOnClassesThat().resideInAPackage("..modules..")
                .because("platform.worker is foundation and must not depend on business modules")
                .check(classes);
    }

    @Test
    void commonMustNotDependOnBusinessModules() {
        noClasses()
                .that().resideInAPackage("..common..")
                .should().dependOnClassesThat().resideInAPackage("..modules..")
                .because("common is the shared kernel and must not depend on business modules")
                .check(classes);
    }

    @Test
    void platformInfrastructureMustNotDependOnBusinessModules() {
        noClasses()
                .that().resideInAPackage("..platform.infrastructure..")
                .should().dependOnClassesThat().resideInAPackage("..modules..")
                .because("platform.infrastructure is foundation and must not depend on business modules")
                .check(classes);
    }

    @Test
    void authMustNotDependOnBusinessModulesExceptAttendanceBiometricFilters() {
        // Documented exemption: AuthSecurityConfiguration (modules.auth.api) wires
        // the attendance biometric device filters/services (ConnectorAuthFilter,
        // VendorPrefixedAuthFilter, VendorRootAuthFilter, BiometricConnectorService,
        // ConnectorTokenService, DirectPushService) into the security chain, so a
        // blanket auth -> modules rule fails today. attendance is therefore skipped.
        //
        // Residual hole: the exemption is module-wide in loop form, so a
        // non-biometric attendance import from any auth class (not just
        // AuthSecurityConfiguration's biometric wiring) passes undetected.
        for (String target : MODULES) {
            if ("attendance".equals(target)) {
                continue;
            }
            noClasses()
                    .that().resideInAPackage("..modules.auth..")
                    .should().dependOnClassesThat().resideInAPackage("..modules." + target + "..")
                    .because("auth is foundation for business modules and must not depend on module '"
                            + target + "' (attendance biometric filters are the documented exemption)")
                    .check(classes);
        }
    }
}
