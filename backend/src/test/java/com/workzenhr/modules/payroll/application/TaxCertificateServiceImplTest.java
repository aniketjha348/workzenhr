package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.TaxCertificate;
import com.workzenhr.modules.payroll.infrastructure.TaxCertificateRepository;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import com.workzenhr.platform.tenant.ObjectStoragePort;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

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
    private final ObjectStoragePort objectStoragePort = mock(ObjectStoragePort.class);
    private final EmployeePayrollProfilePort profilePort = mock(EmployeePayrollProfilePort.class);

    private TaxCertificateServiceImpl serviceWithPort() {
        return new TaxCertificateServiceImpl(repository, objectStoragePort);
    }

    private TaxCertificateServiceImpl enrichingService() {
        return new TaxCertificateServiceImpl(repository, objectStoragePort, profilePort);
    }

    private static EmployeePayrollProfilePort.EmployeePayrollProfile profile(
            String employeeId, String code, String name) {
        return new EmployeePayrollProfilePort.EmployeePayrollProfile(
                employeeId, false, true, null, null, null, code, name, null, null);
    }

    private static List<String> idsOf(Iterable<String> ids) {
        List<String> out = new ArrayList<>();
        ids.forEach(out::add);
        return out;
    }

    private static byte[] pdfBytes() {
        return "%PDF-1.7 fake-but-magical".getBytes(StandardCharsets.UTF_8);
    }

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

    // --- Task 12: multipart import storing bytes + scoped streaming download ---

    @Test
    void importHappyPathStoresPdfAndDerivesForm130ForFy2026_27() {
        byte[] pdf = pdfBytes();
        String key = TENANT + "/uuid-form130.pdf";
        when(objectStoragePort.generateKey(TENANT, "form130.pdf")).thenReturn(key);
        ArgumentCaptor<TaxCertificate> entityCaptor = ArgumentCaptor.forClass(TaxCertificate.class);
        when(repository.save(entityCaptor.capture()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        TaxCertificateResponse response = serviceWithPort().importTaxCertificate(
                TENANT, "hr@acme.test", EMPLOYEE, "2026-27", true, false,
                "cert-old", "  form130.pdf  ", pdf);

        assertThat(response.employeeId()).isEqualTo(EMPLOYEE);
        assertThat(response.financialYear()).isEqualTo("2026-27");
        assertThat(response.formNumber()).isEqualTo("130");
        assertThat(response.status()).isEqualTo("IMPORTED");
        assertThat(response.fileName()).isEqualTo("form130.pdf");
        assertThat(response.mimeType()).isEqualTo("application/pdf");
        assertThat(response.sizeBytes()).isEqualTo(pdf.length);
        assertThat(response.isDuplicate()).isTrue();
        assertThat(response.annexureIByThisEmployer()).isFalse();
        assertThat(response.supersedesId()).isEqualTo("cert-old");
        assertThat(response.createdByEmail()).isEqualTo("hr@acme.test");

        ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(objectStoragePort).generateKey(TENANT, "form130.pdf");
        verify(objectStoragePort).put(eq(key), bytesCaptor.capture(), eq("application/pdf"));
        assertThat(bytesCaptor.getValue()).containsExactly(pdf);

        TaxCertificate entity = entityCaptor.getValue();
        assertThat(entity.getTenantId()).isEqualTo(TENANT);
        assertThat(entity.getStoragePath()).isEqualTo(key);
        assertThat(entity.getFormNumber()).isEqualTo("130");
        assertThat(entity.getMimeType()).isEqualTo("application/pdf");
        assertThat(entity.getSizeBytes()).isEqualTo(pdf.length);
    }

    @Test
    void importDerivesForm16ForEarlierYearAndFallsBackFileName() {
        byte[] pdf = pdfBytes();
        when(objectStoragePort.generateKey(TENANT, "certificate.pdf"))
                .thenReturn(TENANT + "/uuid-certificate.pdf");
        when(repository.save(any(TaxCertificate.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        TaxCertificateResponse response = serviceWithPort().importTaxCertificate(
                TENANT, "hr@acme.test", EMPLOYEE, "2025-26", null, null, null, "   ", pdf);

        assertThat(response.formNumber()).isEqualTo("16");
        assertThat(response.fileName()).isEqualTo("certificate.pdf");
        assertThat(response.isDuplicate()).isFalse();
        assertThat(response.annexureIByThisEmployer()).isFalse();
        assertThat(response.supersedesId()).isNull();
        verify(objectStoragePort).generateKey(TENANT, "certificate.pdf");
        verify(objectStoragePort).put(eq(TENANT + "/uuid-certificate.pdf"), any(byte[].class),
                eq("application/pdf"));
    }

    @Test
    void importBlankEmployeeIs400AndNeverStores() {
        assertThatThrownBy(() -> serviceWithPort().importTaxCertificate(
                TENANT, "hr@acme.test", "  ", "2026-27", null, null, null, "f.pdf", pdfBytes()))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex.errorCode()).isEqualTo("VALIDATION_FAILED");
                });
        verify(objectStoragePort, never()).generateKey(anyString(), anyString());
        verify(objectStoragePort, never()).put(anyString(), any(byte[].class), anyString());
        verify(repository, never()).save(any(TaxCertificate.class));
    }

    @Test
    void importBlankFinancialYearIs400AndNeverStores() {
        assertThatThrownBy(() -> serviceWithPort().importTaxCertificate(
                TENANT, "hr@acme.test", EMPLOYEE, " ", null, null, null, "f.pdf", pdfBytes()))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex.errorCode()).isEqualTo("VALIDATION_FAILED");
                });
        verify(objectStoragePort, never()).generateKey(anyString(), anyString());
        verify(objectStoragePort, never()).put(anyString(), any(byte[].class), anyString());
        verify(repository, never()).save(any(TaxCertificate.class));
    }

    @Test
    void importNonPdfIs422AndNeverStores() {
        byte[] notPdf = "not a pdf at all".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> serviceWithPort().importTaxCertificate(
                TENANT, "hr@acme.test", EMPLOYEE, "2026-27", null, null, null, "f.pdf", notPdf))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(422);
                    assertThat(ex.errorCode()).isEqualTo("UNSUPPORTED_TYPE");
                });
        verify(objectStoragePort, never()).generateKey(anyString(), anyString());
        verify(objectStoragePort, never()).put(anyString(), any(byte[].class), anyString());
        verify(repository, never()).save(any(TaxCertificate.class));
    }

    @Test
    void importSaveFailureDeletesStoredObjectAndRethrows() {
        String key = TENANT + "/uuid-form.pdf";
        when(objectStoragePort.generateKey(TENANT, "form.pdf")).thenReturn(key);
        when(repository.save(any(TaxCertificate.class)))
                .thenThrow(new RuntimeException("db boom"));

        assertThatThrownBy(() -> serviceWithPort().importTaxCertificate(
                TENANT, "hr@acme.test", EMPLOYEE, "2026-27", null, null, null, "form.pdf", pdfBytes()))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("db boom");

        verify(objectStoragePort).put(eq(key), any(byte[].class), eq("application/pdf"));
        verify(objectStoragePort).delete(key);
    }

    @Test
    void importWithLegacyNullPortServiceThrowsClearBusinessException() {
        // Legacy 1-arg ctor (T11 tests) keeps compiling; import needs storage.
        assertThatThrownBy(() -> service.importTaxCertificate(
                TENANT, "hr@acme.test", EMPLOYEE, "2026-27", null, null, null, "form.pdf", pdfBytes()))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.errorCode()).isEqualTo("STORAGE_NOT_CONFIGURED");
                    assertThat(ex.status()).isEqualTo(501);
                });
        verify(repository, never()).save(any(TaxCertificate.class));
    }

    @Test
    void downloadSelfOwnPublishedReturnsBytes() {
        byte[] pdf = pdfBytes();
        TaxCertificate cert = downloadableCertificate("cert-1", EMPLOYEE, "PUBLISHED",
                TENANT + "/key.pdf");
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "cert-1"))
                .thenReturn(Optional.of(cert));
        when(objectStoragePort.get(TENANT + "/key.pdf")).thenReturn(pdf);

        TaxCertificateDownloadResult result =
                serviceWithPort().downloadTaxCertificate(TENANT, EMPLOYEE, "cert-1");

        assertThat(result.fileName()).isEqualTo("form16-cert-1.pdf");
        assertThat(result.mimeType()).isEqualTo("application/pdf");
        assertThat(result.sizeBytes()).isEqualTo(pdf.length);
        assertThat(result.bytes()).containsExactly(pdf);
    }

    @Test
    void downloadSelfOtherEmployeeIs404AndNeverReadsStorage() {
        TaxCertificate cert = downloadableCertificate("cert-1", EMPLOYEE, "PUBLISHED",
                TENANT + "/key.pdf");
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "cert-1"))
                .thenReturn(Optional.of(cert));

        assertThatThrownBy(() -> serviceWithPort().downloadTaxCertificate(
                TENANT, "emp-other", "cert-1"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(404);
                    assertThat(ex.errorCode()).isEqualTo("NOT_FOUND");
                    assertThat(ex.getMessage()).isEqualTo("Tax certificate not found.");
                });
        verify(objectStoragePort, never()).get(anyString());
    }

    // Fix round 1 (defense-in-depth): privileged workspace scope is EXACTLY
    // null; a blank effective id is self-scope with no match → 404, never a
    // fall-through to privileged. Pre-fix this returned the bytes.

    @Test
    void downloadBlankEffectiveEmployeeEmptyStringIs404NotPrivileged() {
        TaxCertificate cert = downloadableCertificate("cert-1", EMPLOYEE, "PUBLISHED",
                TENANT + "/key.pdf");
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "cert-1"))
                .thenReturn(Optional.of(cert));
        when(objectStoragePort.get(TENANT + "/key.pdf")).thenReturn(pdfBytes());

        assertThatThrownBy(() -> serviceWithPort().downloadTaxCertificate(
                TENANT, "", "cert-1"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(404);
                    assertThat(ex.errorCode()).isEqualTo("NOT_FOUND");
                    assertThat(ex.getMessage()).isEqualTo("Tax certificate not found.");
                });
        verify(objectStoragePort, never()).get(anyString());
    }

    @Test
    void downloadBlankEffectiveEmployeeWhitespaceIs404NotPrivileged() {
        TaxCertificate cert = downloadableCertificate("cert-1", EMPLOYEE, "PUBLISHED",
                TENANT + "/key.pdf");
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "cert-1"))
                .thenReturn(Optional.of(cert));
        when(objectStoragePort.get(TENANT + "/key.pdf")).thenReturn(pdfBytes());

        assertThatThrownBy(() -> serviceWithPort().downloadTaxCertificate(
                TENANT, "   ", "cert-1"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(404);
                    assertThat(ex.errorCode()).isEqualTo("NOT_FOUND");
                    assertThat(ex.getMessage()).isEqualTo("Tax certificate not found.");
                });
        verify(objectStoragePort, never()).get(anyString());
    }

    @Test
    void downloadSelfUnpublishedIs409AndNeverReadsStorage() {
        TaxCertificate cert = downloadableCertificate("cert-1", EMPLOYEE, "AUTHENTICATED",
                TENANT + "/key.pdf");
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "cert-1"))
                .thenReturn(Optional.of(cert));

        assertThatThrownBy(() -> serviceWithPort().downloadTaxCertificate(
                TENANT, EMPLOYEE, "cert-1"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(409);
                    assertThat(ex.errorCode()).isEqualTo("CONFLICT");
                    assertThat(ex.getMessage()).isEqualTo("This certificate is not published yet.");
                });
        verify(objectStoragePort, never()).get(anyString());
    }

    @Test
    void downloadPrivilegedOtherEmployeeUnpublishedReturnsBytes() {
        byte[] pdf = pdfBytes();
        TaxCertificate cert = downloadableCertificate("cert-1", "emp-other", "IMPORTED",
                TENANT + "/key.pdf");
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "cert-1"))
                .thenReturn(Optional.of(cert));
        when(objectStoragePort.get(TENANT + "/key.pdf")).thenReturn(pdf);

        TaxCertificateDownloadResult result =
                serviceWithPort().downloadTaxCertificate(TENANT, null, "cert-1");

        assertThat(result.bytes()).containsExactly(pdf);
        assertThat(result.sizeBytes()).isEqualTo(pdf.length);
    }

    @Test
    void downloadNullStoragePathIs404CertificateFile() {
        TaxCertificate cert = downloadableCertificate("cert-1", EMPLOYEE, "PUBLISHED", "  ");
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "cert-1"))
                .thenReturn(Optional.of(cert));

        assertThatThrownBy(() -> serviceWithPort().downloadTaxCertificate(TENANT, null, "cert-1"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(404);
                    assertThat(ex.errorCode()).isEqualTo("NOT_FOUND");
                    assertThat(ex.getMessage()).isEqualTo("Certificate file not found.");
                });
        verify(objectStoragePort, never()).get(anyString());
    }

    @Test
    void downloadPortNotFoundIs404CertificateFile() {
        TaxCertificate cert = downloadableCertificate("cert-1", EMPLOYEE, "PUBLISHED",
                TENANT + "/missing.pdf");
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "cert-1"))
                .thenReturn(Optional.of(cert));
        when(objectStoragePort.get(TENANT + "/missing.pdf"))
                .thenThrow(new BusinessException("NOT_FOUND", 404,
                        "Object not found: " + TENANT + "/missing.pdf"));

        assertThatThrownBy(() -> serviceWithPort().downloadTaxCertificate(TENANT, null, "cert-1"))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(404);
                    assertThat(ex.errorCode()).isEqualTo("NOT_FOUND");
                    assertThat(ex.getMessage()).isEqualTo("Certificate file not found.");
                });
    }

    // --- Task 13 (§7b H5): name/code batch enrichment + FY-derived formLabel ---

    @Test
    void listEnrichesNameCodeAndFormLabelFromOneBatchProfilesCall() {
        TaxCertificate first = certificate("cert-1", "2025-26", "16", "IMPORTED",
                LocalDateTime.of(2026, 4, 10, 9, 0));
        first.setEmployeeId("emp-1");
        TaxCertificate second = certificate("cert-2", "2026-27", "130", "IMPORTED",
                LocalDateTime.of(2027, 4, 10, 9, 0));
        second.setEmployeeId("emp-2");
        when(repository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT))
                .thenReturn(List.of(first, second));
        when(profilePort.profilesById(eq(TENANT), any()))
                .thenReturn(Map.of("emp-1", profile("emp-1", "E001", "Asha Rao")));

        List<TaxCertificateResponse> result = enrichingService().listTaxCertificates(TENANT, null, null, null);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).employeeName()).isEqualTo("Asha Rao");
        assertThat(result.get(0).employeeCode()).isEqualTo("E001");
        assertThat(result.get(0).formLabel()).isEqualTo("Form 16");
        // No profile row for emp-2: name/code null, formLabel still FY-derived.
        assertThat(result.get(1).employeeName()).isNull();
        assertThat(result.get(1).employeeCode()).isNull();
        assertThat(result.get(1).formLabel()).isEqualTo("Form 130");
        ArgumentCaptor<Iterable<String>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(profilePort, org.mockito.Mockito.times(1)).profilesById(eq(TENANT), captor.capture());
        assertThat(idsOf(captor.getValue())).containsExactlyInAnyOrder("emp-1", "emp-2");
    }

    @Test
    void listMyEnrichesTheSingleEmployee() {
        when(repository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(TENANT, EMPLOYEE))
                .thenReturn(List.of(certificate("cert-1", "2026-27", "130", "PUBLISHED",
                        LocalDateTime.of(2027, 4, 10, 9, 0))));
        when(profilePort.profilesById(eq(TENANT), any()))
                .thenReturn(Map.of(EMPLOYEE, profile(EMPLOYEE, "E001", "Asha Rao")));

        List<TaxCertificateResponse> mine = enrichingService().listMyTaxCertificates(TENANT, EMPLOYEE);

        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).employeeName()).isEqualTo("Asha Rao");
        assertThat(mine.get(0).employeeCode()).isEqualTo("E001");
        assertThat(mine.get(0).formLabel()).isEqualTo("Form 130");
        ArgumentCaptor<Iterable<String>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(profilePort, org.mockito.Mockito.times(1)).profilesById(eq(TENANT), captor.capture());
        assertThat(idsOf(captor.getValue())).containsExactly(EMPLOYEE);
    }

    @Test
    void publishEnrichesTheSingleEmployee() {
        TaxCertificate cert = certificate("cert-1", "2025-26", "16", "AUTHENTICATED",
                LocalDateTime.of(2026, 4, 10, 9, 0));
        when(repository.findByTenantIdAndIdAndDeletedAtIsNull(TENANT, "cert-1"))
                .thenReturn(Optional.of(cert));
        when(repository.save(any(TaxCertificate.class))).thenAnswer(inv -> inv.getArgument(0));
        when(profilePort.profilesById(eq(TENANT), any()))
                .thenReturn(Map.of(EMPLOYEE, profile(EMPLOYEE, "E001", "Asha Rao")));

        TaxCertificateResponse response =
                enrichingService().publishTaxCertificate(TENANT, "hr@acme.test", "cert-1");

        assertThat(response.status()).isEqualTo("PUBLISHED");
        assertThat(response.employeeName()).isEqualTo("Asha Rao");
        assertThat(response.employeeCode()).isEqualTo("E001");
        assertThat(response.formLabel()).isEqualTo("Form 16");
        verify(profilePort, org.mockito.Mockito.times(1)).profilesById(eq(TENANT), any());
    }

    @Test
    void formLabelBoundariesAndMalformedFallback() {
        // FY-derived (mirrors calculators/tax-certificate.ts): <2026 Form 16, >=2026 Form 130.
        assertThat(PayrollMapper.certificate(certificate("c", "2025-26", "16", "IMPORTED", null)).formLabel())
                .isEqualTo("Form 16");
        assertThat(PayrollMapper.certificate(certificate("c", "2026-27", "130", "IMPORTED", null)).formLabel())
                .isEqualTo("Form 130");
        // Malformed FY: fall back to the stored form number.
        assertThat(PayrollMapper.certificate(certificate("c", "garbage", "16", "IMPORTED", null)).formLabel())
                .isEqualTo("Form 16");
        assertThat(PayrollMapper.certificate(certificate("c", null, "130", "IMPORTED", null)).formLabel())
                .isEqualTo("Form 130");
        // Malformed FY and no form number: null.
        assertThat(PayrollMapper.certificate(certificate("c", "garbage", null, "IMPORTED", null)).formLabel())
                .isNull();
        assertThat(PayrollMapper.certificate(certificate("c", null, null, "IMPORTED", null)).formLabel())
                .isNull();
        // Null profile (legacy overload): name/code null, formLabel still derived.
        TaxCertificateResponse bare =
                PayrollMapper.certificate(certificate("c", "2026-27", "130", "IMPORTED", null), null);
        assertThat(bare.employeeName()).isNull();
        assertThat(bare.employeeCode()).isNull();
        assertThat(bare.formLabel()).isEqualTo("Form 130");
    }

    private TaxCertificate downloadableCertificate(String id, String employeeId, String status,
                                                    String storagePath) {
        TaxCertificate cert = certificate(id, "2026-27", "130", status,
                LocalDateTime.of(2027, 4, 10, 9, 0));
        cert.setEmployeeId(employeeId);
        cert.setStoragePath(storagePath);
        return cert;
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
