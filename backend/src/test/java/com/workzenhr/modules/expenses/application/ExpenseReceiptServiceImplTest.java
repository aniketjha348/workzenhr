package com.workzenhr.modules.expenses.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import com.workzenhr.modules.expenses.infrastructure.ExpenseClaimRepository;
import com.workzenhr.platform.tenant.ObjectStoragePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Receipt capture (issue #115): ownership/status rules, bytes stored through
 * the foundation storage port, and inline reads honouring claim visibility.
 */
class ExpenseReceiptServiceImplTest {

    private ExpenseClaimRepository repository;
    private ObjectStoragePort storage;
    private ExpenseReceiptServiceImpl service;

    private static final byte[] PDF = "%PDF-1.7 receipt".getBytes(StandardCharsets.US_ASCII);

    @BeforeEach
    void setUp() {
        repository = mock(ExpenseClaimRepository.class);
        storage = mock(ObjectStoragePort.class);
        service = new ExpenseReceiptServiceImpl(repository, storage);
        when(storage.generateKey(anyString(), anyString())).thenReturn("tenant-1/receipt-key.pdf");
        when(repository.save(any(ExpenseClaim.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static ExpenseActorContext ownerCtx() {
        return new ExpenseActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-1", "emp-1",
                List.of("expenses:request"));
    }

    private static ExpenseActorContext approverCtx() {
        return new ExpenseActorContext("tenant-1", "mgr@example.com", "DEPT_MANAGER", "user-9", "emp-mgr",
                List.of("expenses:approve"));
    }

    private static ExpenseClaim claim(String status, String employeeId) {
        ExpenseClaim claim = new ExpenseClaim();
        claim.setId("claim-1");
        claim.setTenantId("tenant-1");
        claim.setEmployeeId(employeeId);
        claim.setCategory("FOOD");
        claim.setTitle("Team lunch");
        claim.setAmount(new java.math.BigDecimal("250.00"));
        claim.setExpenseDate("2026-12-10");
        claim.setStatus(status);
        return claim;
    }

    private void givenClaim(ExpenseClaim claim) {
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.of(claim));
    }

    @Test
    void attachStoresBytesAndMetadataOnTheClaim() {
        givenClaim(claim(ExpenseClaim.STATUS_DRAFT, "emp-1"));

        service.attachReceipt(ownerCtx(), "claim-1", "C:\\temp\\Lunch bill.pdf", PDF);

        verify(storage).put("tenant-1/receipt-key.pdf", PDF, "application/pdf");
        ArgumentCaptor<ExpenseClaim> captor = ArgumentCaptor.forClass(ExpenseClaim.class);
        verify(repository).save(captor.capture());
        ExpenseClaim saved = captor.getValue();
        assertEquals("Lunch bill.pdf", saved.getReceiptName());
        assertEquals("tenant-1/receipt-key.pdf", saved.getReceiptKey());
        assertEquals("application/pdf", saved.getReceiptMime());
        assertEquals((long) PDF.length, saved.getReceiptSize());
    }

    @Test
    void attachOnlyByTheOwner() {
        givenClaim(claim(ExpenseClaim.STATUS_DRAFT, "emp-1"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.attachReceipt(approverCtx(), "claim-1", "x.pdf", PDF));

        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
        verify(storage, never()).put(anyString(), any(), anyString());
    }

    @Test
    void attachRejectedOnceTheClaimIsApprovedOrPaid() {
        givenClaim(claim(ExpenseClaim.STATUS_APPROVED, "emp-1"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.attachReceipt(ownerCtx(), "claim-1", "x.pdf", PDF));

        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        verify(storage, never()).put(anyString(), any(), anyString());
    }

    @Test
    void attachUnsupportedFileNeverTouchesStorage() {
        givenClaim(claim(ExpenseClaim.STATUS_DRAFT, "emp-1"));

        assertThrows(BusinessException.class,
                () -> service.attachReceipt(ownerCtx(), "claim-1", "x.html",
                        "<html>".getBytes(StandardCharsets.UTF_8)));

        verify(storage, never()).put(anyString(), any(), anyString());
        verify(repository, never()).save(any(ExpenseClaim.class));
    }

    @Test
    void replacingAReceiptDeletesTheOldObject() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_SUBMITTED, "emp-1");
        claim.setReceiptKey("tenant-1/old-receipt.pdf");
        givenClaim(claim);

        service.attachReceipt(ownerCtx(), "claim-1", "new.pdf", PDF);

        verify(storage).delete("tenant-1/old-receipt.pdf");
    }

    @Test
    void approverReadsTheReceiptOfASubmittedClaimInline() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_SUBMITTED, "emp-1");
        claim.setReceiptKey("tenant-1/receipt-key.pdf");
        claim.setReceiptMime("application/pdf");
        claim.setReceiptName("Lunch bill.pdf");
        givenClaim(claim);
        when(storage.get("tenant-1/receipt-key.pdf")).thenReturn(PDF);

        ExpenseReceiptDownload result = service.downloadReceipt(approverCtx(), "claim-1");

        assertArrayEquals(PDF, result.content());
        assertEquals("application/pdf", result.mimeType());
        assertEquals("Lunch bill.pdf", result.fileName());
    }

    @Test
    void approverCannotReadAnotherEmployeesDraftReceipt() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_DRAFT, "emp-1");
        claim.setReceiptKey("tenant-1/receipt-key.pdf");
        givenClaim(claim);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.downloadReceipt(approverCtx(), "claim-1"));

        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
        verify(storage, never()).get(anyString());
    }

    @Test
    void ownerReadsOwnReceipt() {
        ExpenseClaim claim = claim(ExpenseClaim.STATUS_DRAFT, "emp-1");
        claim.setReceiptKey("tenant-1/receipt-key.pdf");
        givenClaim(claim);
        when(storage.get("tenant-1/receipt-key.pdf")).thenReturn(PDF);

        assertEquals(PDF.length, service.downloadReceipt(ownerCtx(), "claim-1").content().length);
    }

    @Test
    void downloadWithoutAttachedReceiptIsNotFound() {
        givenClaim(claim(ExpenseClaim.STATUS_SUBMITTED, "emp-1"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.downloadReceipt(ownerCtx(), "claim-1"));

        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
        verify(storage, never()).get(anyString());
    }

    @Test
    void downloadMissingClaimIsNotFoundBeforeVisibility() {
        when(repository.findByIdAndTenantIdAndDeletedAtIsNull("claim-1", "tenant-1"))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.downloadReceipt(ownerCtx(), "claim-1"));

        assertEquals(ErrorCodes.NOT_FOUND, ex.errorCode());
    }
}
