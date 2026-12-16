package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.TdsChallan;
import com.workzenhr.modules.payroll.infrastructure.TdsChallanRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Implementation of {@link TdsChallanService} — port of the TDS challan
 * register.
 *
 * <p>Rules mirrored: a challan serial is unique per tenant/FY/quarter among
 * live rows (409), amounts cannot be negative, and deletes are soft deletes.
 * The list narrows by financial year and quarter when given.
 */
@Service
@Transactional(readOnly = true)
public class TdsChallanServiceImpl implements TdsChallanService {

    private final TdsChallanRepository repository;

    public TdsChallanServiceImpl(TdsChallanRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<TdsChallanResponse> listTdsChallans(String tenantId, String financialYear, Integer quarter) {
        String tenant = PayrollMapper.tenant(tenantId);
        List<TdsChallan> challans;
        if (financialYear == null || financialYear.isBlank()) {
            challans = repository.findByTenantIdAndDeletedAtIsNullOrderByFinancialYearDescQuarterDesc(tenant);
        } else if (quarter == null) {
            challans = repository.findByTenantIdAndFinancialYearAndDeletedAtIsNullOrderByQuarterDesc(tenant, financialYear);
        } else {
            challans = repository.findByTenantIdAndFinancialYearAndQuarterAndDeletedAtIsNull(tenant, financialYear,
                    quarter);
        }
        return challans.stream().map(PayrollMapper::challan).toList();
    }

    @Override
    public TdsChallansListResponse listTdsChallansWithTotals(String tenantId, String financialYear, Integer quarter) {
        List<TdsChallanResponse> rows = listTdsChallans(tenantId, financialYear, quarter);
        java.math.BigDecimal tds = java.math.BigDecimal.ZERO;
        java.math.BigDecimal interest = java.math.BigDecimal.ZERO;
        java.math.BigDecimal fee = java.math.BigDecimal.ZERO;
        for (TdsChallanResponse row : rows) {
            tds = tds.add(PayrollMapper.zeroIfNull(row.tdsAmount()));
            interest = interest.add(PayrollMapper.zeroIfNull(row.interestAmount()));
            fee = fee.add(PayrollMapper.zeroIfNull(row.feeAmount()));
        }
        return new TdsChallansListResponse(rows, new TdsChallansListResponse.TdsChallanTotals(tds, interest, fee));
    }

    @Override
    @Transactional
    public TdsChallanResponse createTdsChallan(String tenantId, String actorEmail,
                                               TdsChallanCreateRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String financialYear = PayrollMapper.trimToNull(request.financialYear());
        String serial = PayrollMapper.trimToNull(request.challanSerial());
        if (financialYear == null) {
            throw PayrollMapper.invalid("Financial year is required.");
        }
        if (serial == null) {
            throw PayrollMapper.invalid("Challan serial is required.");
        }
        if (repository.findByTenantIdAndFinancialYearAndQuarterAndChallanSerialAndDeletedAtIsNull(
                tenant, financialYear, request.quarter(), serial).isPresent()) {
            throw PayrollMapper.conflict("This challan serial is already recorded for that quarter.");
        }
        requireNonNegative(request.tdsAmount(), "TDS amount");
        requireNonNegative(request.interestAmount(), "Interest");
        requireNonNegative(request.feeAmount(), "Fee");

        TdsChallan challan = new TdsChallan();
        challan.setTenantId(tenant);
        challan.setFinancialYear(financialYear);
        challan.setQuarter(request.quarter());
        challan.setSection(request.section());
        challan.setChallanSerial(serial);
        challan.setBsrCode(PayrollMapper.trimToNull(request.bsrCode()));
        challan.setBin(PayrollMapper.trimToNull(request.bin()));
        challan.setDepositDate(request.depositDate());
        challan.setTdsAmount(request.tdsAmount());
        challan.setInterestAmount(request.interestAmount());
        challan.setFeeAmount(request.feeAmount());
        challan.setStatus(PayrollMapper.trimToNull(request.status()) == null ? "DEPOSITED" : request.status());
        challan.setNote(PayrollMapper.trimToNull(request.note()));
        return PayrollMapper.challan(repository.save(challan));
    }

    @Override
    @Transactional
    public TdsChallanResponse patchTdsChallan(String tenantId, String actorEmail, String challanId,
                                              TdsChallanPatchRequest request) {
        TdsChallan challan = find(tenantId, challanId);
        if (request.bsrCode() != null) {
            challan.setBsrCode(PayrollMapper.trimToNull(request.bsrCode()));
        }
        if (request.bin() != null) {
            challan.setBin(PayrollMapper.trimToNull(request.bin()));
        }
        if (request.depositDate() != null) {
            challan.setDepositDate(request.depositDate());
        }
        if (request.tdsAmount() != null) {
            requireNonNegative(request.tdsAmount(), "TDS amount");
            challan.setTdsAmount(request.tdsAmount());
        }
        if (request.interestAmount() != null) {
            requireNonNegative(request.interestAmount(), "Interest");
            challan.setInterestAmount(request.interestAmount());
        }
        if (request.feeAmount() != null) {
            requireNonNegative(request.feeAmount(), "Fee");
            challan.setFeeAmount(request.feeAmount());
        }
        if (request.status() != null) {
            challan.setStatus(request.status());
        }
        if (request.note() != null) {
            challan.setNote(PayrollMapper.trimToNull(request.note()));
        }
        return PayrollMapper.challan(repository.save(challan));
    }

    @Override
    @Transactional
    public TdsChallanResponse deleteTdsChallan(String tenantId, String actorEmail, String challanId) {
        TdsChallan challan = find(tenantId, challanId);
        challan.setDeletedAt(LocalDateTime.now());
        return PayrollMapper.challan(repository.save(challan));
    }

    private TdsChallan find(String tenantId, String challanId) {
        return repository.findByTenantIdAndIdAndDeletedAtIsNull(PayrollMapper.tenant(tenantId), challanId)
                .orElseThrow(() -> PayrollMapper.notFound("TDS challan"));
    }

    private static void requireNonNegative(java.math.BigDecimal value, String label) {
        if (value != null && value.signum() < 0) {
            throw PayrollMapper.invalid(label + " cannot be negative.");
        }
    }
}
