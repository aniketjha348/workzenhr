package com.workzenhr.modules.expenses.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import com.workzenhr.modules.expenses.infrastructure.ExpenseClaimRepository;
import com.workzenhr.platform.tenant.ObjectStoragePort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

/**
 * Default {@link ExpenseReceiptService}: validates and sniffs the upload,
 * stores the bytes through the foundation {@link ObjectStoragePort} (the
 * documents module owns the driver) and keeps only metadata on the claim.
 *
 * <p>Receipts are inline-previewable formats only; the download endpoint
 * re-applies the claim read rules so approvers and finance can view the file
 * for any claim they may already read.
 */
@Service
@Transactional(readOnly = true)
public class ExpenseReceiptServiceImpl implements ExpenseReceiptService {

    private static final String PERM_READ_ALL = "expenses:read_all";
    private static final String PERM_APPROVE = "expenses:approve";

    /** Statuses where the receipt can still be added/replaced by the owner. */
    private static final Set<String> EDITABLE_STATUSES = Set.of(
            ExpenseClaim.STATUS_DRAFT, ExpenseClaim.STATUS_SUBMITTED, ExpenseClaim.STATUS_REJECTED);

    private final ExpenseClaimRepository expenseClaimRepository;
    private final ObjectStoragePort objectStoragePort;

    public ExpenseReceiptServiceImpl(ExpenseClaimRepository expenseClaimRepository,
                                     ObjectStoragePort objectStoragePort) {
        this.expenseClaimRepository = expenseClaimRepository;
        this.objectStoragePort = objectStoragePort;
    }

    @Override
    @Transactional
    public void attachReceipt(ExpenseActorContext ctx, String claimId, String fileName, byte[] content) {
        String tenantId = ExpenseClaimGuards.requireTenant(ctx);
        ExpenseClaim claim = findClaim(claimId, tenantId);
        if (ctx.employeeId() == null || !ctx.employeeId().equals(claim.getEmployeeId())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "You can only attach receipts to your own expense claims.");
        }
        if (!EDITABLE_STATUSES.contains(claim.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Receipts can only be changed while the claim is draft, submitted or rejected.");
        }

        String mimeType = ExpenseReceipts.validate(content);
        String displayName = ExpenseReceipts.safeFileName(fileName);
        String oldKey = claim.getReceiptKey();
        String key = objectStoragePort.generateKey(tenantId, displayName);
        objectStoragePort.put(key, content, mimeType);

        try {
            claim.setReceiptName(displayName);
            claim.setReceiptKey(key);
            claim.setReceiptMime(mimeType);
            claim.setReceiptSize((long) content.length);
            expenseClaimRepository.save(claim);
        } catch (RuntimeException ex) {
            bestEffortDelete(key);
            throw ex;
        }
        // Replacing a receipt must not leave the old object behind.
        if (oldKey != null && !oldKey.equals(key)) {
            bestEffortDelete(oldKey);
        }
    }

    @Override
    public ExpenseReceiptDownload downloadReceipt(ExpenseActorContext ctx, String claimId) {
        String tenantId = ExpenseClaimGuards.requireTenant(ctx);
        ExpenseClaim claim = findClaim(claimId, tenantId);
        ExpenseClaimGuards.assertCanReadClaim(ctx, claim, PERM_READ_ALL, PERM_APPROVE);
        if (claim.getReceiptKey() == null || claim.getReceiptKey().isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "No receipt attached to this claim.");
        }
        byte[] content = objectStoragePort.get(claim.getReceiptKey());
        if (content == null) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "No receipt attached to this claim.");
        }
        String mimeType = claim.getReceiptMime() == null ? "application/octet-stream" : claim.getReceiptMime();
        String fileName = claim.getReceiptName() == null ? "receipt" : claim.getReceiptName();
        return new ExpenseReceiptDownload(content, mimeType, fileName);
    }

    private ExpenseClaim findClaim(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Expense claim not found.");
        }
        return expenseClaimRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Expense claim not found."));
    }

    private void bestEffortDelete(String key) {
        try {
            objectStoragePort.delete(key);
        } catch (RuntimeException ignored) {
            // Orphan cleanup is best-effort; the claim metadata is authoritative.
        }
    }
}
