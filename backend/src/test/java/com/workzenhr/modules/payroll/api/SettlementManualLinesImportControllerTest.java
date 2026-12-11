package com.workzenhr.modules.payroll.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.modules.payroll.application.SettlementManualLinesCsvParser;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Wave V6 controller shell tests: the {@code payroll:process} gate (same as
 * payroll-run creation), delegation to the stateless parser, and the route /
 * consumes contract ({@code text/csv} or {@code text/plain} raw body). The
 * provider mock only answers for the exact permission string, so a wrong
 * gate constant fails loudly.
 */
class SettlementManualLinesImportControllerTest {

    static final String TENANT = "tenant-a";

    final CurrentUserProvider provider = mock(CurrentUserProvider.class);
    final CurrentUser actor = new CurrentUser("user-1", TENANT, "hr@acme.test", "Hr", "ADMIN",
            "ACTIVE", null, false, List.of("*"), SessionScope.TENANT);

    @Test
    void importCsvDelegatesToParserBehindProcessGate() {
        when(provider.requireTenantUser("payroll:process")).thenReturn(actor);
        SettlementManualLinesImportController controller =
                new SettlementManualLinesImportController(new SettlementManualLinesCsvParser(), provider);

        var response = controller.importSettlementLinesCsv(
                "employeeId,noticePay\nemp-1,3000\nemp-2,-1");

        assertThat(response.success()).isTrue();
        assertThat(response.data()).isNotNull();
        assertThat(response.data().imported()).isEqualTo(1);
        assertThat(response.data().lines()).hasSize(1);
        assertThat(response.data().lines().get(0).employeeId()).isEqualTo("emp-1");
        assertThat(response.data().lines().get(0).noticePay()).isEqualByComparingTo("3000");
        assertThat(response.data().errors()).hasSize(1);
        assertThat(response.data().errors().get(0).row()).isEqualTo(3);
        assertThat(response.data().errors().get(0).field()).isEqualTo("noticePay");
    }

    @Test
    void importCsvWithoutProcessPermissionRefusesBeforeParser() {
        SettlementManualLinesCsvParser parser = mock(SettlementManualLinesCsvParser.class);
        when(provider.requireTenantUser("payroll:process"))
                .thenThrow(new BusinessException("FORBIDDEN", 403, "Missing payroll:process"));
        SettlementManualLinesImportController controller =
                new SettlementManualLinesImportController(parser, provider);

        assertThatThrownBy(() -> controller.importSettlementLinesCsv("employeeId\nemp-1"))
                .isInstanceOfSatisfying(BusinessException.class, error -> {
                    assertThat(error.status()).isEqualTo(403);
                });
        verify(parser, never()).parse(any());
    }

    @Test
    void routeAndConsumesContract() throws Exception {
        RequestMapping classMapping = SettlementManualLinesImportController.class
                .getAnnotation(RequestMapping.class);
        assertThat(classMapping).isNotNull();
        assertThat(classMapping.value()).containsExactly("/api/v1/tenant/payroll/runs/settlement-lines");

        Method method = SettlementManualLinesImportController.class
                .getMethod("importSettlementLinesCsv", String.class);
        PostMapping post = method.getAnnotation(PostMapping.class);
        assertThat(post).isNotNull();
        assertThat(post.value()).containsExactly("/import-csv");
        assertThat(Arrays.asList(post.consumes())).contains("text/plain", "text/csv");
    }
}
