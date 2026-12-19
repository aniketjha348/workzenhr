package com.workzenhr.modules.expenses.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import com.workzenhr.modules.expenses.domain.ExpensePolicy;
import com.workzenhr.modules.expenses.infrastructure.ExpenseClaimRepository;
import com.workzenhr.modules.expenses.infrastructure.ExpensePolicyRepository;
import com.workzenhr.platform.tenant.TenantAuditPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Expense policy rules (issue #115): per-category defaults, admin-only writes,
 * limit validation, entry-time spend lookup and the submit receipt gate.
 */
class ExpensePolicyServiceImplTest {

    private ExpensePolicyRepository policyRepository;
    private ExpenseClaimRepository claimRepository;
    private ExpensePolicyServiceImpl service;

    @BeforeEach
    void setUp() {
        policyRepository = mock(ExpensePolicyRepository.class);
        claimRepository = mock(ExpenseClaimRepository.class);
        service = new ExpensePolicyServiceImpl(policyRepository, claimRepository, null);
    }

    private static ExpenseActorContext employeeCtx() {
        return new ExpenseActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-1", "emp-1",
                List.of("expenses:request"));
    }

    private static ExpenseActorContext approverCtx() {
        return new ExpenseActorContext("tenant-1", "mgr@example.com", "DEPT_MANAGER", "user-9", "emp-mgr",
                List.of("expenses:approve"));
    }

    private static ExpensePolicy policy(String category, String monthly, String annual, boolean receipt) {
        ExpensePolicy policy = new ExpensePolicy();
        policy.setId("policy-" + category);
        policy.setTenantId("tenant-1");
        policy.setCategory(category);
        policy.setMonthlyLimit(monthly == null ? null : new BigDecimal(monthly));
        policy.setAnnualLimit(annual == null ? null : new BigDecimal(annual));
        policy.setReceiptRequired(receipt);
        return policy;
    }

    // ------------------------------------------------------------------ list

    @Test
    void listReturnsEveryCategoryDefaultedWhenNothingIsStored() {
        when(policyRepository.findByTenantIdOrderByCategory("tenant-1")).thenReturn(List.of());

        ExpensePolicyListResponse response = service.listPolicies(employeeCtx());

        assertEquals(ExpenseClaim.CATEGORIES.size(), response.rows().size());
        assertEquals(ExpenseClaim.CATEGORIES, response.rows().stream().map(ExpensePolicyDTO::category).toList());
        assertTrue(response.rows().stream().noneMatch(ExpensePolicyDTO::configured));
        assertTrue(response.rows().stream().allMatch(r -> r.monthlyLimit() == null && !r.receiptRequired()));
    }

    @Test
    void listMergesStoredRowsOverDefaults() {
        when(policyRepository.findByTenantIdOrderByCategory("tenant-1"))
                .thenReturn(List.of(policy("FOOD", "200", "2000", true)));

        ExpensePolicyListResponse response = service.listPolicies(employeeCtx());

        ExpensePolicyDTO food = response.rows().stream()
                .filter(r -> "FOOD".equals(r.category())).findFirst().orElseThrow();
        assertTrue(food.configured());
        assertEquals(0, new BigDecimal("200").compareTo(food.monthlyLimit()));
        assertTrue(food.receiptRequired());
        ExpensePolicyDTO travel = response.rows().stream()
                .filter(r -> "TRAVEL".equals(r.category())).findFirst().orElseThrow();
        assertFalse(travel.configured());
        assertNull(travel.monthlyLimit());
    }

    @Test
    void listWithoutAnyExpensePermissionForbidden() {
        ExpenseActorContext nobody = new ExpenseActorContext("tenant-1", "x@example.com", "EMPLOYEE",
                "user-x", "emp-x", List.of());
        BusinessException ex = assertThrows(BusinessException.class, () -> service.listPolicies(nobody));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
    }

    // ------------------------------------------------------------------ upsert

    @Test
    void upsertRequiresApproveOrSettingsManage() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.upsertPolicy(
                employeeCtx(), "FOOD", new ExpensePolicyUpsertRequest(
                        new BigDecimal("100"), null, true)));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
        verify(policyRepository, never()).save(any(ExpensePolicy.class));
    }

    @Test
    void settingsManageHolderCanUpsert() {
        ExpenseActorContext admin = new ExpenseActorContext("tenant-1", "admin@example.com", "HR_ADMIN",
                "user-hr", "emp-hr", List.of("settings:manage"));
        when(policyRepository.findByTenantIdAndCategory("tenant-1", "FOOD")).thenReturn(Optional.empty());
        when(policyRepository.save(any(ExpensePolicy.class))).thenAnswer(inv -> {
            ExpensePolicy p = inv.getArgument(0);
            p.setId("policy-new");
            return p;
        });

        ExpensePolicyDTO dto = service.upsertPolicy(admin, "FOOD", new ExpensePolicyUpsertRequest(
                new BigDecimal("200"), new BigDecimal("2000"), true));

        assertTrue(dto.configured());
        assertEquals("FOOD", dto.category());
        assertTrue(dto.receiptRequired());
    }

    @Test
    void upsertCreatesThenUpdatesTheSameRow() {
        when(policyRepository.findByTenantIdAndCategory("tenant-1", "FOOD")).thenReturn(Optional.empty());
        when(policyRepository.save(any(ExpensePolicy.class))).thenAnswer(inv -> {
            ExpensePolicy p = inv.getArgument(0);
            p.setId("policy-new");
            return p;
        });
        service.upsertPolicy(approverCtx(), "FOOD", new ExpensePolicyUpsertRequest(
                new BigDecimal("100"), new BigDecimal("1000"), true));

        ExpensePolicy existing = policy("FOOD", "100", "1000", true);
        when(policyRepository.findByTenantIdAndCategory("tenant-1", "FOOD"))
                .thenReturn(Optional.of(existing));
        when(policyRepository.save(existing)).thenReturn(existing);
        ExpensePolicyDTO updated = service.upsertPolicy(approverCtx(), "FOOD",
                new ExpensePolicyUpsertRequest(null, null, false));

        assertNull(updated.monthlyLimit());
        assertNull(updated.annualLimit());
        assertFalse(updated.receiptRequired());
        verify(policyRepository).save(existing);
    }

    @Test
    void upsertUnknownCategoryRejected() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.upsertPolicy(
                approverCtx(), "PETS", new ExpensePolicyUpsertRequest(null, null, false)));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
    }

    @Test
    void upsertMonthlyAboveAnnualRejected() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.upsertPolicy(
                approverCtx(), "FOOD", new ExpensePolicyUpsertRequest(
                        new BigDecimal("500"), new BigDecimal("100"), false)));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
        verify(policyRepository, never()).save(any(ExpensePolicy.class));
    }

    @Test
    void upsertWritesTenantAudit() {
        TenantAuditPort audit = mock(TenantAuditPort.class);
        ExpensePolicyServiceImpl audited = new ExpensePolicyServiceImpl(policyRepository, claimRepository, audit);
        when(policyRepository.findByTenantIdAndCategory("tenant-1", "FOOD")).thenReturn(Optional.empty());
        when(policyRepository.save(any(ExpensePolicy.class))).thenAnswer(inv -> {
            ExpensePolicy p = inv.getArgument(0);
            p.setId("policy-new");
            return p;
        });

        audited.upsertPolicy(approverCtx(), "FOOD", new ExpensePolicyUpsertRequest(
                new BigDecimal("200"), null, true));

        verify(audit).write(eq("tenant-1"), eq("mgr@example.com"), eq("DEPT_MANAGER"),
                eq("expense.policy.updated"), eq("EXPENSE_POLICY"), eq("policy-new"), any(), any());
    }

    // ------------------------------------------------------------------ check

    @Test
    void checkSumsCommittedClaimsForMonthAndYear() {
        when(policyRepository.findByTenantIdAndCategory("tenant-1", "FOOD"))
                .thenReturn(Optional.of(policy("FOOD", "200", "2000", true)));
        when(claimRepository.sumCommittedAmountForPeriod(eq("tenant-1"), eq("emp-1"), eq("FOOD"),
                eq(List.of("SUBMITTED", "APPROVED", "REIMBURSED")), anyString()))
                .thenReturn(new BigDecimal("150.00"));

        ExpensePolicyCheckResponse response = service.checkPolicy(employeeCtx(), "FOOD", new BigDecimal("250"));

        assertEquals(0, new BigDecimal("200").compareTo(response.monthlyLimit()));
        assertEquals(0, new BigDecimal("150.00").compareTo(response.monthlySpent()));
        assertEquals(0, new BigDecimal("150.00").compareTo(response.annualSpent()));
        assertTrue(response.receiptRequired());
        String monthPrefix = LocalDate.now().toString().substring(0, 7) + "%";
        String yearPrefix = LocalDate.now().toString().substring(0, 4) + "%";
        verify(claimRepository).sumCommittedAmountForPeriod(eq("tenant-1"), eq("emp-1"), eq("FOOD"),
                any(), eq(monthPrefix));
        verify(claimRepository).sumCommittedAmountForPeriod(eq("tenant-1"), eq("emp-1"), eq("FOOD"),
                any(), eq(yearPrefix));
    }

    @Test
    void checkWithoutStoredPolicyReturnsUncappedDefaults() {
        when(policyRepository.findByTenantIdAndCategory("tenant-1", "TEAM")).thenReturn(Optional.empty());
        when(claimRepository.sumCommittedAmountForPeriod(anyString(), anyString(), anyString(), any(), anyString()))
                .thenReturn(BigDecimal.ZERO);

        ExpensePolicyCheckResponse response = service.checkPolicy(employeeCtx(), "TEAM", null);

        assertNull(response.monthlyLimit());
        assertNull(response.annualLimit());
        assertFalse(response.receiptRequired());
        assertEquals(0, BigDecimal.ZERO.compareTo(response.amount()));
    }

    @Test
    void checkWithoutEmployeeProfileReportsZeroSpend() {
        ExpenseActorContext noProfile = new ExpenseActorContext(
                "tenant-1", "x@example.com", "EMPLOYEE", "user-x", null, List.of("expenses:request"));
        when(policyRepository.findByTenantIdAndCategory("tenant-1", "FOOD")).thenReturn(Optional.empty());

        ExpensePolicyCheckResponse response = service.checkPolicy(noProfile, "FOOD", new BigDecimal("10"));

        assertEquals(0, BigDecimal.ZERO.compareTo(response.monthlySpent()));
        verify(claimRepository, never())
                .sumCommittedAmountForPeriod(anyString(), anyString(), anyString(), any(), anyString());
    }

    // ------------------------------------------------------------------ receipt gate

    @Test
    void receiptGateBlocksSubmitWithoutReceiptWhenPolicyRequiresOne() {
        when(policyRepository.findByTenantIdAndCategory("tenant-1", "FOOD"))
                .thenReturn(Optional.of(policy("FOOD", null, null, true)));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.assertReceiptGate(employeeCtx(), "FOOD", false));

        assertEquals("RECEIPT_REQUIRED", ex.errorCode());
        assertEquals(422, ex.status());
    }

    @Test
    void receiptGatePassesWithReceiptOrWithoutPolicy() {
        when(policyRepository.findByTenantIdAndCategory("tenant-1", "FOOD"))
                .thenReturn(Optional.of(policy("FOOD", null, null, true)));
        service.assertReceiptGate(employeeCtx(), "FOOD", true);

        when(policyRepository.findByTenantIdAndCategory("tenant-1", "TEAM")).thenReturn(Optional.empty());
        service.assertReceiptGate(employeeCtx(), "TEAM", false);
    }

    @Test
    void receiptRequiredIsTenantScopedAndDefaultsFalse() {
        when(policyRepository.findByTenantIdAndCategory("tenant-1", "FOOD"))
                .thenReturn(Optional.of(policy("FOOD", null, null, true)));
        assertTrue(service.receiptRequired("tenant-1", "FOOD"));
        assertFalse(service.receiptRequired("tenant-1", "TEAM"));
        assertFalse(service.receiptRequired(null, "FOOD"));
        verify(policyRepository, never()).findByTenantIdAndCategory("tenant-2", "FOOD");
    }
}
