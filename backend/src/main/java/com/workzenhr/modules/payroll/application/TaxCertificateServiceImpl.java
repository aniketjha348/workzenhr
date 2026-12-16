package com.workzenhr.modules.payroll.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.payroll.domain.TaxCertificate;
import com.workzenhr.modules.payroll.infrastructure.TaxCertificateRepository;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import com.workzenhr.platform.tenant.ObjectStoragePort;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Implementation of {@link TaxCertificateService} — the Form 16 lifecycle from
 * the TS certificate service.
 *
 * <p>State machine mirrored: {@code IMPORTED} (official TRACES PDF captured
 * by upload) → {@code AUTHENTICATED} (TRACES details recorded) →
 * {@code PUBLISHED} (visible to the employee) → {@code WITHDRAWN}. Publishing
 * requires an authenticated certificate and withdrawing requires a published
 * one; both are conflicts otherwise.
 *
 * <p>Bytes go through the foundation {@link ObjectStoragePort} (documents-owned
 * adapter — payroll must not import the documents module): import stores the
 * PDF and persists its key as {@code storagePath}; download reads the bytes
 * back for the controller to stream. No PDF is generated here — the legally
 * valid certificate is the TRACES file the employer imports.
 */
@Service
@Transactional(readOnly = true)
public class TaxCertificateServiceImpl implements TaxCertificateService {

    private static final String IMPORTED = "IMPORTED";
    private static final String AUTHENTICATED = "AUTHENTICATED";
    private static final String PUBLISHED = "PUBLISHED";
    private static final String WITHDRAWN = "WITHDRAWN";

    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.ISO_8859_1);
    private static final String APPLICATION_PDF = "application/pdf";

    private final TaxCertificateRepository repository;
    private final ObjectStoragePort objectStoragePort;
    private final EmployeePayrollProfilePort profilePort;

    @Autowired
    public TaxCertificateServiceImpl(TaxCertificateRepository repository,
                                     ObjectStoragePort objectStoragePort,
                                     EmployeePayrollProfilePort profilePort) {
        this.repository = repository;
        this.objectStoragePort = objectStoragePort;
        this.profilePort = profilePort;
    }

    /**
     * Legacy profile-less constructor (Task 13): storage works, enrichment
     * degrades to null name/code. Keeps the T12 two-arg test constructions
     * compiling; Spring uses the {@link Autowired} ctor above.
     */
    public TaxCertificateServiceImpl(TaxCertificateRepository repository,
                                     ObjectStoragePort objectStoragePort) {
        this(repository, objectStoragePort, null);
    }

    /**
     * Legacy storage-less constructor (Task 11 tests construct the service
     * this way): list/authenticate/publish/withdraw work unchanged, but
     * import and download — which need the stored bytes — fail with a clear
     * {@code STORAGE_NOT_CONFIGURED} (501) {@link BusinessException} instead
     * of an NPE. Production wiring always uses the {@link Autowired} ctor.
     */
    public TaxCertificateServiceImpl(TaxCertificateRepository repository) {
        this(repository, null);
    }

    private ObjectStoragePort requireObjectStoragePort() {
        if (objectStoragePort == null) {
            throw new BusinessException("STORAGE_NOT_CONFIGURED", 501,
                    "Object storage is not configured for tax certificates.");
        }
        return objectStoragePort;
    }

    @Override
    public List<TaxCertificateResponse> listTaxCertificates(String tenantId, String financialYear,
                                                            String employeeId, String status) {
        String tenant = PayrollMapper.tenant(tenantId);
        String fy = PayrollMapper.trimToNull(financialYear);
        String employee = PayrollMapper.trimToNull(employeeId);
        String certificateStatus = PayrollMapper.trimToNull(status);
        List<TaxCertificate> certificates;
        if (employee != null && fy != null && certificateStatus != null) {
            certificates = repository.findByTenantIdAndEmployeeIdAndFinancialYearAndStatusAndDeletedAtIsNull(
                    tenant, employee, fy, certificateStatus);
        } else if (employee != null && fy != null) {
            certificates = repository.findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNull(
                    tenant, employee, fy);
        } else if (employee != null && certificateStatus != null) {
            certificates = repository.findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(
                    tenant, employee, certificateStatus);
        } else if (employee != null) {
            certificates = repository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(
                    tenant, employee);
        } else if (fy != null && certificateStatus != null) {
            certificates = repository.findByTenantIdAndFinancialYearAndStatusAndDeletedAtIsNull(
                    tenant, fy, certificateStatus);
        } else if (fy != null) {
            certificates = repository.findByTenantIdAndFinancialYearAndDeletedAtIsNullOrderByCreatedAtDesc(
                    tenant, fy);
        } else if (certificateStatus != null) {
            certificates = repository.findByTenantIdAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(
                    tenant, certificateStatus);
        } else {
            certificates = repository.findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(tenant);
        }
        // Task 13 (audit §7b H5): ONE batch profile lookup over the distinct
        // employees stamps employeeName/employeeCode (null-safe).
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles = profilesById(tenant,
                certificates.stream().map(TaxCertificate::getEmployeeId)
                        .filter(Objects::nonNull).distinct().toList());
        return certificates.stream()
                .map(certificate -> PayrollMapper.certificate(certificate,
                        profiles.get(certificate.getEmployeeId())))
                .toList();
    }

    @Override
    public List<TaxCertificateResponse> listMyTaxCertificates(String tenantId, String employeeId) {
        // Direct employee-scoped finder: delegating with financialYear=null
        // compiled the derived query to `financial_year IS NULL` (always empty).
        String tenant = PayrollMapper.tenant(tenantId);
        List<TaxCertificate> certificates =
                repository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(tenant, employeeId);
        // Task 13: single-employee enrichment (one single-id batch call).
        EmployeePayrollProfilePort.EmployeePayrollProfile profile = profileFor(tenant, employeeId);
        return certificates.stream()
                .map(certificate -> PayrollMapper.certificate(certificate, profile))
                .toList();
    }

    @Override
    @Transactional
    public TaxCertificateResponse importTaxCertificate(String tenantId, String actorEmail,
                                                       String employeeId, String financialYear,
                                                       Boolean isDuplicate,
                                                       Boolean annexureIByThisEmployer,
                                                       String supersedesId, String fileName,
                                                       byte[] content) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employee = PayrollMapper.trimToNull(employeeId);
        String fyRaw = PayrollMapper.trimToNull(financialYear);
        if (employee == null || fyRaw == null) {
            throw PayrollMapper.invalid("Employee and financial year are required.");
        }
        // Existing FY validation (YYYY-YY, end = start + 1), reused from the
        // contractor TDS service in this package; also yields the start year
        // the form-number rule below switches on.
        String fy = ContractorTdsServiceImpl.parseFyLabel(fyRaw);
        if (!isPdf(content)) {
            throw new BusinessException("UNSUPPORTED_TYPE", 422,
                    "Only a PDF certificate can be imported.");
        }
        ObjectStoragePort storage = requireObjectStoragePort();
        String effectiveFileName = PayrollMapper.trimToNull(fileName);
        if (effectiveFileName == null) {
            effectiveFileName = "certificate.pdf";
        }
        String storagePath = storage.generateKey(tenant, effectiveFileName);
        storage.put(storagePath, content, APPLICATION_PDF);

        TaxCertificate certificate = new TaxCertificate();
        certificate.setTenantId(tenant);
        certificate.setEmployeeId(employee);
        certificate.setFinancialYear(fy);
        certificate.setFormNumber(formNumberForFinancialYear(fy));
        certificate.setStatus(IMPORTED);
        certificate.setIsDuplicate(Boolean.TRUE.equals(isDuplicate));
        certificate.setAnnexureIByThisEmployer(Boolean.TRUE.equals(annexureIByThisEmployer));
        certificate.setSupersedesId(PayrollMapper.trimToNull(supersedesId));
        certificate.setStoragePath(storagePath);
        certificate.setFileName(effectiveFileName);
        certificate.setMimeType(APPLICATION_PDF);
        certificate.setSizeBytes(content.length);
        certificate.setCreatedByEmail(PayrollMapper.trimToNull(actorEmail));
        TaxCertificate saved;
        try {
            saved = repository.save(certificate);
        } catch (RuntimeException e) {
            // DB write failed after the bytes landed: remove the orphaned
            // object (DocumentServiceImpl precedent) and rethrow untouched.
            try {
                storage.delete(storagePath);
            } catch (RuntimeException cleanupFailure) {
                e.addSuppressed(cleanupFailure);
            }
            throw e;
        }
        return PayrollMapper.certificate(saved, profileFor(tenant, saved.getEmployeeId()));
    }

    /** FY rule (FE {@code certificateForFinancialYear} parity): start year ≥2026 → Form 130, else Form 16. */
    static String formNumberForFinancialYear(String financialYear) {
        int startYear = Integer.parseInt(financialYear.substring(0, 4));
        return startYear >= 2026 ? "130" : "16";
    }

    /** PDF magic sniff, mirroring DocumentServiceImpl (claimed type is never trusted). */
    private static boolean isPdf(byte[] content) {
        if (content == null || content.length < PDF_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < PDF_MAGIC.length; i++) {
            if (content[i] != PDF_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    @Override
    @Transactional
    public TaxCertificateResponse authenticateTaxCertificate(String tenantId, String actorEmail,
                                                             String certificateId,
                                                             TaxCertificateAuthenticateRequest request) {
        TaxCertificate certificate = find(tenantId, certificateId);
        if (PUBLISHED.equals(certificate.getStatus()) || WITHDRAWN.equals(certificate.getStatus())) {
            throw PayrollMapper.conflict("A published certificate cannot be re-authenticated.");
        }
        certificate.setAuthenticationMethod(PayrollMapper.trimToNull(request.authenticationMethod()));
        certificate.setSignatoryName(PayrollMapper.trimToNull(request.signatoryName()));
        certificate.setControlNumber(PayrollMapper.trimToNull(request.controlNumber()));
        certificate.setTracesDownloadedAt(request.tracesDownloadedAt());
        certificate.setAuthenticatedAt(LocalDateTime.now());
        certificate.setStatus(AUTHENTICATED);
        TaxCertificate saved = repository.save(certificate);
        return PayrollMapper.certificate(saved,
                profileFor(PayrollMapper.tenant(tenantId), saved.getEmployeeId()));
    }

    @Override
    @Transactional
    public TaxCertificateResponse publishTaxCertificate(String tenantId, String actorEmail, String certificateId) {
        TaxCertificate certificate = find(tenantId, certificateId);
        if (!AUTHENTICATED.equals(certificate.getStatus())) {
            throw PayrollMapper.conflict("Only an authenticated certificate can be published.");
        }
        certificate.setStatus(PUBLISHED);
        certificate.setPublishedAt(LocalDateTime.now());
        TaxCertificate saved = repository.save(certificate);
        return PayrollMapper.certificate(saved,
                profileFor(PayrollMapper.tenant(tenantId), saved.getEmployeeId()));
    }

    @Override
    @Transactional
    public TaxCertificateResponse withdrawTaxCertificate(String tenantId, String actorEmail, String certificateId) {
        TaxCertificate certificate = find(tenantId, certificateId);
        if (!PUBLISHED.equals(certificate.getStatus())) {
            throw PayrollMapper.conflict("Only a published certificate can be withdrawn.");
        }
        certificate.setStatus(WITHDRAWN);
        certificate.setPublishedAt(null);
        TaxCertificate saved = repository.save(certificate);
        return PayrollMapper.certificate(saved,
                profileFor(PayrollMapper.tenant(tenantId), saved.getEmployeeId()));
    }

    @Override
    public TaxCertificateDownloadResult downloadTaxCertificate(String tenantId,
                                                               String effectiveEmployeeId,
                                                               String certificateId) {
        TaxCertificate certificate = find(tenantId, certificateId);
        // Self scope (non-null effective employee, computed by the controller):
        // another employee's certificate is a plain 404 (existence never leaks)
        // and an unpublished own certificate is the existing 409. Privileged
        // workspace scope is EXACTLY null (Task 12 Q1) and may download ANY
        // status — the employee/PUBLISHED checks below are intentionally
        // skipped only for it. A BLANK effective id is NOT privileged
        // (fix round 1, defense-in-depth): it falls into the mismatch → 404
        // path, and can never match because import validates the
        // certificate employee id as non-blank.
        boolean selfScoped = effectiveEmployeeId != null;
        if (selfScoped) {
            if (!effectiveEmployeeId.equals(certificate.getEmployeeId())) {
                throw PayrollMapper.notFound("Tax certificate");
            }
            if (!PUBLISHED.equals(certificate.getStatus())) {
                throw PayrollMapper.conflict("This certificate is not published yet.");
            }
        }
        String path = PayrollMapper.trimToNull(certificate.getStoragePath());
        if (path == null) {
            throw PayrollMapper.notFound("Certificate file");
        }
        ObjectStoragePort storage = requireObjectStoragePort();
        byte[] bytes;
        try {
            bytes = storage.get(path);
        } catch (BusinessException e) {
            if ("NOT_FOUND".equals(e.errorCode())) {
                throw PayrollMapper.notFound("Certificate file");
            }
            throw e;
        }
        if (bytes == null) {
            throw PayrollMapper.notFound("Certificate file");
        }
        return new TaxCertificateDownloadResult(
                PayrollMapper.trimToNull(certificate.getFileName()),
                PayrollMapper.trimToNull(certificate.getMimeType()),
                bytes.length,
                bytes);
    }

    /**
     * Task 13 enrichment funnel: ONE {@code profilesById} call for the given
     * ids (lists pass the distinct employees; single-certificate paths pass
     * just that certificate's employee). A null port (legacy wiring) or
     * null/empty ids degrade to an empty map — name/code stay null.
     */
    private Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profilesById(
            String tenant, Collection<String> employeeIds) {
        if (profilePort == null || employeeIds == null || employeeIds.isEmpty()) {
            return Map.of();
        }
        Map<String, EmployeePayrollProfilePort.EmployeePayrollProfile> profiles =
                profilePort.profilesById(tenant, employeeIds);
        return profiles == null ? Map.of() : profiles;
    }

    private EmployeePayrollProfilePort.EmployeePayrollProfile profileFor(String tenant, String employeeId) {
        if (employeeId == null) {
            return null;
        }
        return profilesById(tenant, List.of(employeeId)).get(employeeId);
    }

    private TaxCertificate find(String tenantId, String certificateId) {
        return repository.findByTenantIdAndIdAndDeletedAtIsNull(PayrollMapper.tenant(tenantId), certificateId)
                .orElseThrow(() -> PayrollMapper.notFound("Tax certificate"));
    }
}
