package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.payroll.domain.TaxCertificate;
import com.workzenhr.modules.payroll.infrastructure.TaxCertificateRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@code listMyTaxCertificates} must use the employee-scoped finder directly.
 * The previous delegation passed {@code financialYear=null} into
 * {@code findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNull}, which
 * Spring Data compiles to {@code financial_year IS NULL} — always empty.
 * These tests pin the fixed call (audit C2); no status filtering is added
 * here (deferred follow-up).
 */
class TaxCertificateServiceImplTest {

    private static final String TENANT = "tenant-a";
    private static final String EMPLOYEE = "emp-1";

    private final TaxCertificateRepository repository = mock(TaxCertificateRepository.class);
    private final TaxCertificateServiceImpl service = new TaxCertificateServiceImpl(repository);

    @Test
    void listMyUsesEmployeeScopedFinderAndMapsRows() {
        TaxCertificate first = certificate("cert-1", "2025-26", "16", "PUBLISHED",
                LocalDateTime.of(2026, 4, 10, 9, 0));
        TaxCertificate second = certificate("cert-2", "2026-27", "130", "PUBLISHED",
                LocalDateTime.of(2027, 4, 10, 9, 0));
        when(repository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT, EMPLOYEE))
                .thenReturn(List.of(first, second));

        List<TaxCertificateResponse> mine = service.listMyTaxCertificates(TENANT, EMPLOYEE);

        assertThat(mine).hasSize(2);
        assertThat(mine.get(0).id()).isEqualTo("cert-1");
        assertThat(mine.get(0).employeeId()).isEqualTo(EMPLOYEE);
        assertThat(mine.get(0).financialYear()).isEqualTo("2025-26");
        assertThat(mine.get(0).formNumber()).isEqualTo("16");
        assertThat(mine.get(0).status()).isEqualTo("PUBLISHED");
        assertThat(mine.get(0).fileName()).isEqualTo("form16-cert-1.pdf");
        assertThat(mine.get(1).id()).isEqualTo("cert-2");
        assertThat(mine.get(1).financialYear()).isEqualTo("2026-27");
        assertThat(mine.get(1).formNumber()).isEqualTo("130");

        verify(repository).findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT, EMPLOYEE);
        // The buggy null-FY delegation must stay gone.
        verify(repository, never()).findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNull(
                anyString(), anyString(), isNull());
    }

    @Test
    void listMyTrimsTenantViaPayrollMapper() {
        when(repository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
                eq(TENANT), eq(EMPLOYEE))).thenReturn(List.of());

        assertThat(service.listMyTaxCertificates("  " + TENANT + "  ", EMPLOYEE)).isEmpty();
        verify(repository).findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT, EMPLOYEE);
    }

    // --- Fix round 1: full filter matrix for listTaxCertificates ---
    // Pre-fix probes (existing finders only) ran RED at runtime: FY-only fell
    // through to the unfiltered finder (service :52) and employee+status
    // invoked the employee+FY finder with null FY (service :43).

    @Test
    void fyOnlyUsesFinancialYearFinderNeverUnfiltered() {
        when(repository.findByTenantIdAndFinancialYearAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT, "2026-27"))
                .thenReturn(List.of(certificate("cert-fy", "2026-27", "130", "IMPORTED",
                        LocalDateTime.of(2027, 4, 10, 9, 0))));

        List<TaxCertificateResponse> result = service.listTaxCertificates(TENANT, "2026-27", null, null);

        assertThat(result).extracting(TaxCertificateResponse::id).containsExactly("cert-fy");
        verify(repository).findByTenantIdAndFinancialYearAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT, "2026-27");
        verify(repository, never()).findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(anyString());
    }

    @Test
    void employeeWithStatusUsesEmployeeStatusFinderNeverNullFinancialYearFinder() {
        when(repository.findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(
                TENANT, EMPLOYEE, "PUBLISHED"))
                .thenReturn(List.of(certificate("cert-es", "2026-27", "130", "PUBLISHED",
                        LocalDateTime.of(2027, 4, 10, 9, 0))));

        List<TaxCertificateResponse> result = service.listTaxCertificates(TENANT, null, EMPLOYEE, "PUBLISHED");

        assertThat(result).extracting(TaxCertificateResponse::id).containsExactly("cert-es");
        verify(repository).findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(
                TENANT, EMPLOYEE, "PUBLISHED");
        verify(repository, never()).findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNull(
                anyString(), anyString(), isNull());
    }

    @Test
    void employeeFinancialYearAndStatusUsesTripleFinder() {
        when(repository.findByTenantIdAndEmployeeIdAndFinancialYearAndStatusAndDeletedAtIsNull(
                TENANT, EMPLOYEE, "2026-27", "PUBLISHED"))
                .thenReturn(List.of(certificate("cert-triple", "2026-27", "130", "PUBLISHED",
                        LocalDateTime.of(2027, 4, 10, 9, 0))));

        List<TaxCertificateResponse> result =
                service.listTaxCertificates(TENANT, "2026-27", EMPLOYEE, "PUBLISHED");

        assertThat(result).extracting(TaxCertificateResponse::id).containsExactly("cert-triple");
        verify(repository).findByTenantIdAndEmployeeIdAndFinancialYearAndStatusAndDeletedAtIsNull(
                TENANT, EMPLOYEE, "2026-27", "PUBLISHED");
    }

    @Test
    void employeeOnlyUsesEmployeeScopedFinderRegression() {
        when(repository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT, EMPLOYEE))
                .thenReturn(List.of(certificate("cert-emp", "2025-26", "16", "IMPORTED",
                        LocalDateTime.of(2026, 4, 10, 9, 0))));

        List<TaxCertificateResponse> result = service.listTaxCertificates(TENANT, null, EMPLOYEE, null);

        assertThat(result).extracting(TaxCertificateResponse::id).containsExactly("cert-emp");
        verify(repository).findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT, EMPLOYEE);
        verify(repository, never()).findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNull(
                anyString(), anyString(), isNull());
    }

    @Test
    void employeeAndFinancialYearUsesExistingFinder() {
        when(repository.findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNull(
                TENANT, EMPLOYEE, "2025-26"))
                .thenReturn(List.of(certificate("cert-efy", "2025-26", "16", "IMPORTED",
                        LocalDateTime.of(2026, 4, 10, 9, 0))));

        List<TaxCertificateResponse> result =
                service.listTaxCertificates(TENANT, "2025-26", EMPLOYEE, null);

        assertThat(result).extracting(TaxCertificateResponse::id).containsExactly("cert-efy");
        verify(repository).findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNull(
                TENANT, EMPLOYEE, "2025-26");
    }

    @Test
    void financialYearAndStatusUsesExistingFinder() {
        when(repository.findByTenantIdAndFinancialYearAndStatusAndDeletedAtIsNull(
                TENANT, "2026-27", "PUBLISHED"))
                .thenReturn(List.of(certificate("cert-fys", "2026-27", "130", "PUBLISHED",
                        LocalDateTime.of(2027, 4, 10, 9, 0))));

        List<TaxCertificateResponse> result =
                service.listTaxCertificates(TENANT, "2026-27", null, "PUBLISHED");

        assertThat(result).extracting(TaxCertificateResponse::id).containsExactly("cert-fys");
        verify(repository).findByTenantIdAndFinancialYearAndStatusAndDeletedAtIsNull(
                TENANT, "2026-27", "PUBLISHED");
    }

    @Test
    void statusOnlyUsesStatusFinder() {
        when(repository.findByTenantIdAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT, "IMPORTED"))
                .thenReturn(List.of(certificate("cert-status", "2026-27", "130", "IMPORTED",
                        LocalDateTime.of(2027, 4, 10, 9, 0))));

        List<TaxCertificateResponse> result = service.listTaxCertificates(TENANT, null, null, "IMPORTED");

        assertThat(result).extracting(TaxCertificateResponse::id).containsExactly("cert-status");
        verify(repository).findByTenantIdAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT, "IMPORTED");
        verify(repository, never()).findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(anyString());
    }

    @Test
    void noFiltersUsesUnfilteredFinder() {
        when(repository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT))
                .thenReturn(List.of(certificate("cert-all", "2025-26", "16", "IMPORTED",
                        LocalDateTime.of(2026, 4, 10, 9, 0))));

        List<TaxCertificateResponse> result = service.listTaxCertificates(TENANT, null, null, null);

        assertThat(result).extracting(TaxCertificateResponse::id).containsExactly("cert-all");
        verify(repository).findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT);
    }

    @Test
    void blankStringParamsAreTreatedAsAbsentAndValuesTrimmed() {
        // All blank -> unfiltered finder (tenant only).
        when(repository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT))
                .thenReturn(List.of());
        assertThat(service.listTaxCertificates(TENANT, "  ", "", "   ")).isEmpty();
        verify(repository).findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT);

        // Blank FY + padded employee/status -> employee+status finder, trimmed values.
        when(repository.findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(
                TENANT, EMPLOYEE, "PUBLISHED"))
                .thenReturn(List.of(certificate("cert-blank", "2026-27", "130", "PUBLISHED",
                        LocalDateTime.of(2027, 4, 10, 9, 0))));
        List<TaxCertificateResponse> result =
                service.listTaxCertificates(TENANT, " ", " " + EMPLOYEE + " ", " PUBLISHED ");
        assertThat(result).extracting(TaxCertificateResponse::id).containsExactly("cert-blank");
        verify(repository).findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(
                TENANT, EMPLOYEE, "PUBLISHED");
    }

    private TaxCertificate certificate(String id, String financialYear, String formNumber,
                                       String status, LocalDateTime createdAt) {
        TaxCertificate certificate = new TaxCertificate();
        certificate.setId(id);
        certificate.setTenantId(TENANT);
        certificate.setEmployeeId(EMPLOYEE);
        certificate.setFinancialYear(financialYear);
        certificate.setFormNumber(formNumber);
        certificate.setStatus(status);
        certificate.setFileName("form16-" + id + ".pdf");
        certificate.setMimeType("application/pdf");
        certificate.setSizeBytes(12345);
        certificate.setCreatedAt(createdAt);
        return certificate;
    }
}
