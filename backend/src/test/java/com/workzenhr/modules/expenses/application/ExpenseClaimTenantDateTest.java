package com.workzenhr.modules.expenses.application;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.workzenhr.common.BusinessException;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Expense date window evaluated against the workspace business date (tenant timezone). */
class ExpenseClaimTenantDateTest {

    private static CreateExpenseClaimRequest request(String date) {
        return new CreateExpenseClaimRequest("Team lunch", "FOOD", date,
                new BigDecimal("450.00"), null, null, false);
    }

    @Test
    void windowAcceptsTodayInTheTenantTimezoneEvenWhenAheadOfServerUtcDate() {
        // Tenant date 2026-12-17 (Asia/Kolkata evening) while the server UTC date is still the 16th.
        LocalDate tenantToday = LocalDate.of(2026, 12, 17);

        assertDoesNotThrow(() -> ExpenseClaimGuards.validateExpenseDateInWindow(tenantToday, tenantToday));
        assertDoesNotThrow(() -> ExpenseClaimGuards.validateCreateRequest(request("2026-12-17"), tenantToday));
    }

    @Test
    void dayAfterTheTenantDateIsStillRejectedAsFuture() {
        LocalDate tenantToday = LocalDate.of(2026, 12, 17);

        BusinessException future = assertThrows(BusinessException.class,
                () -> ExpenseClaimGuards.validateExpenseDateInWindow(
                        LocalDate.of(2026, 12, 18), tenantToday));
        assertEquals("INVALID_EXPENSE_DATE", future.errorCode());
        assertEquals(422, future.status());
        assertEquals("Expense date must be between 2026-09-18 and 2026-12-17.", future.getMessage());
    }

    @Test
    void windowStartMovesWithTheTenantDate() {
        LocalDate tenantToday = LocalDate.of(2026, 12, 17);

        assertDoesNotThrow(() -> ExpenseClaimGuards.validateExpenseDateInWindow(
                LocalDate.of(2026, 9, 18), tenantToday));
        assertThrows(BusinessException.class, () -> ExpenseClaimGuards.validateExpenseDateInWindow(
                LocalDate.of(2026, 9, 17), tenantToday));
    }
}
