package com.workzenhr.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.billing.application.ModuleCatalogServiceImpl;
import com.workzenhr.modules.billing.application.ModuleDefinitionDTO;
import com.workzenhr.modules.reports.application.GlobalSearchServiceImpl;
import com.workzenhr.modules.reports.application.OverviewServiceImpl;
import com.workzenhr.platform.tenant.TenantApiEntitlementPort;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * SEC-02 route-to-module inventory. Every {@code /api/v1/tenant/**} controller
 * route must belong to either a catalog module (feature-gated modules are
 * enforced by {@code ServerIdentityBoundaryFilter} through
 * {@code ModuleCatalogService.gatedModuleFromPath}; always-on modules are
 * deliberately allowed after the subscription lifecycle check) or an explicit
 * cross-module route exception whose service layer gates each embedded
 * feature-gated section through {@link TenantApiEntitlementPort}.
 *
 * <p>Adding a new tenant route prefix fails this test until it is classified,
 * so no tenant API can silently bypass the central entitlement policy.
 */
class TenantApiRouteEntitlementInventoryTest {

    private static final String BASE_PACKAGE = "com.workzenhr";
    private static final String TENANT_PREFIX = "/api/v1/tenant/";

    /**
     * Feature-gated modules (plan + platform feature switch enforced at the
     * boundary) and always-on catalog modules (allowed after subscription
     * lifecycle validation). Route prefixes that are aliases of a catalog
     * module are mapped to the owning module.
     */
    private static final Map<String, String> ROUTE_PREFIX_TO_MODULE = Map.ofEntries(
            // Feature-gated catalog modules.
            Map.entry("attendance", "attendance"),
            Map.entry("leave", "leave"),
            Map.entry("payroll", "payroll"),
            Map.entry("recruitment", "recruitment"),
            Map.entry("performance", "performance"),
            Map.entry("documents", "documents"),
            Map.entry("reports", "reports"),
            // Always-on catalog modules.
            Map.entry("announcements", "announcements"),
            Map.entry("approvals", "approvals"),
            Map.entry("assets", "assets"),
            Map.entry("employees", "employees"),
            Map.entry("id-cards", "employees"),
            Map.entry("ess", "ess"),
            Map.entry("expenses", "expenses"),
            Map.entry("feed", "announcements"),
            Map.entry("helpdesk", "helpdesk"),
            Map.entry("letters", "letters"),
            Map.entry("lifecycle", "lifecycle"),
            Map.entry("notifications", "notifications"),
            Map.entry("organization", "organization"),
            Map.entry("polls", "polls"),
            Map.entry("surveys", "surveys"),
            // Route aliases owned by an always-on catalog module.
            Map.entry("audit-logs", "settings"),
            Map.entry("members", "settings"),
            Map.entry("onboarding", "lifecycle"),
            Map.entry("org-chart", "organization"),
            Map.entry("overview", "dashboard"),
            Map.entry("roles", "settings"),
            Map.entry("settings", "settings"));

    /**
     * Workspace-wide endpoints that compose data from several modules and are
     * therefore not plan-gated at the boundary; their services must gate each
     * embedded feature-gated section through
     * {@link TenantApiEntitlementPort#denialForModule(String, String)}.
     */
    private static final Map<String, String> CROSS_MODULE_ROUTE_EXCEPTIONS = Map.of(
            "search", "Documents and recruitment search sections require the documents and recruitment module entitlements",
            "billing", "Self-serve billing is not a catalog module: it is deliberately reachable when the "
                    + "subscription has expired and every handler gates on the dedicated billing:manage permission");

    @Test
    void everyTenantRoutePrefixIsClassified() {
        Set<String> discovered = tenantRoutePrefixes();

        assertThat(discovered).isNotEmpty();
        Set<String> classified = new TreeSet<>(ROUTE_PREFIX_TO_MODULE.keySet());
        classified.addAll(CROSS_MODULE_ROUTE_EXCEPTIONS.keySet());
        assertThat(discovered)
                .as("Every /api/v1/tenant/** route prefix must map to a catalog module or an explicit cross-module exception")
                .containsExactlyInAnyOrderElementsOf(classified);
    }

    @Test
    void everyMappedModuleExistsInCatalogAndAliasesAreUnique() {
        ModuleCatalogServiceImpl catalog = new ModuleCatalogServiceImpl();

        ROUTE_PREFIX_TO_MODULE.forEach((prefix, moduleKey) ->
                assertThat(catalog.getModule(moduleKey))
                        .as("Route prefix '%s' maps to catalog module '%s'", prefix, moduleKey)
                        .isPresent());
        assertThat(ROUTE_PREFIX_TO_MODULE.keySet())
                .doesNotContainAnyElementsOf(CROSS_MODULE_ROUTE_EXCEPTIONS.keySet());
    }

    @Test
    void boundaryPlanGateMatchesEachRouteClassification() {
        ModuleCatalogServiceImpl catalog = new ModuleCatalogServiceImpl();

        for (Map.Entry<String, String> entry : ROUTE_PREFIX_TO_MODULE.entrySet()) {
            String prefix = entry.getKey();
            String moduleKey = entry.getValue();
            Optional<ModuleDefinitionDTO> definition = catalog.getModule(moduleKey);
            assertThat(definition).isPresent();

            String probePath = TENANT_PREFIX + prefix + "/probe";
            if (definition.get().featureFlag() != null) {
                assertThat(catalog.gatedModuleFromPath(probePath))
                        .as("Feature-gated route '%s' must be enforced by the boundary plan gate", prefix)
                        .contains(moduleKey);
                assertThat(catalog.legacyFeatureModules()).contains(moduleKey);
            } else {
                assertThat(definition.get().featureFlag()).isNull();
                assertThat(catalog.gatedModuleFromPath(probePath))
                        .as("Always-on route '%s' (%s)", prefix, moduleKey)
                        .isEmpty();
            }
        }
    }

    @Test
    void everyFeatureGatedCatalogModuleHasADirectTenantRoute() {
        ModuleCatalogServiceImpl catalog = new ModuleCatalogServiceImpl();

        for (String moduleKey : catalog.legacyFeatureModules()) {
            assertThat(ROUTE_PREFIX_TO_MODULE)
                    .as("Feature-gated module '%s' needs a tenant route prefix", moduleKey)
                    .containsEntry(moduleKey, moduleKey);
            assertThat(catalog.gatedModuleFromPath(TENANT_PREFIX + moduleKey + "/probe"))
                    .contains(moduleKey);
        }
    }

    @Test
    void crossModuleExceptionsAreNotBoundaryPlanGatedAndGateSectionsInServiceLayer() {
        ModuleCatalogServiceImpl catalog = new ModuleCatalogServiceImpl();

        for (String prefix : CROSS_MODULE_ROUTE_EXCEPTIONS.keySet()) {
            assertThat(catalog.gatedModuleFromPath(TENANT_PREFIX + prefix + "/probe"))
                    .as("Cross-module route '%s' stays always-on at the boundary", prefix)
                    .isEmpty();
        }
        assertThat(GlobalSearchServiceImpl.class.getDeclaredConstructors())
                .anySatisfy(constructor -> assertThat(constructor.getParameterTypes())
                        .contains(TenantApiEntitlementPort.class));
        assertThat(OverviewServiceImpl.class.getDeclaredConstructors())
                .anySatisfy(constructor -> assertThat(constructor.getParameterTypes())
                        .contains(TenantApiEntitlementPort.class));
    }

    private static Set<String> tenantRoutePrefixes() {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));

        Set<String> prefixes = new TreeSet<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents(BASE_PACKAGE)) {
            Class<?> type;
            try {
                type = Class.forName(candidate.getBeanClassName());
            } catch (ClassNotFoundException ex) {
                throw new IllegalStateException("Cannot inspect controller " + candidate.getBeanClassName(), ex);
            }
            RequestMapping typeMapping = AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class);
            List<String> typePaths = typeMapping == null ? List.of("") : mappingPaths(typeMapping);
            for (Method method : type.getDeclaredMethods()) {
                RequestMapping methodMapping =
                        AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (methodMapping == null) {
                    continue;
                }
                List<String> methodPaths = mappingPaths(methodMapping);
                for (String typePath : typePaths) {
                    for (String methodPath : methodPaths) {
                        String fullPath = combine(typePath, methodPath);
                        if (fullPath.equals("/api/v1/tenant") || fullPath.startsWith(TENANT_PREFIX)) {
                            String remainder = fullPath.startsWith(TENANT_PREFIX)
                                    ? fullPath.substring(TENANT_PREFIX.length())
                                    : "";
                            String prefix = remainder.isEmpty() ? "" : remainder.split("/", 2)[0];
                            if (!prefix.isEmpty()) {
                                prefixes.add(prefix);
                            }
                        }
                    }
                }
            }
        }
        return prefixes;
    }

    private static List<String> mappingPaths(RequestMapping mapping) {
        String[] paths = mapping.path();
        if (paths.length == 0) {
            paths = mapping.value();
        }
        if (paths.length == 0) {
            return List.of("");
        }
        return List.of(paths);
    }

    private static String combine(String typePath, String methodPath) {
        String left = typePath == null ? "" : typePath.trim();
        String right = methodPath == null ? "" : methodPath.trim();
        if (left.isEmpty()) {
            return right.startsWith("/") ? right : (right.isEmpty() ? "" : "/" + right);
        }
        String normalizedLeft = left.endsWith("/") ? left.substring(0, left.length() - 1) : left;
        if (right.isEmpty()) {
            return normalizedLeft;
        }
        String normalizedRight = right.startsWith("/") ? right : "/" + right;
        return normalizedLeft + normalizedRight;
    }
}
