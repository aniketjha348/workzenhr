package com.workzenhr.modules.payroll.application;

import com.workzenhr.modules.payroll.domain.TaxCertificate;
import com.workzenhr.modules.payroll.infrastructure.TaxCertificateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Implementation of {@link TaxCertificateService} — the Form 16 lifecycle from
 * the TS certificate service.
 *
 * <p>State machine mirrored: {@code IMPORTED} (file metadata captured by
 * upload) → {@code AUTHENTICATED} (TRACES details recorded) → {@code PUBLISHED}
 * (visible to the employee) → {@code WITHDRAWN}. Publishing requires an
 * authenticated certificate and withdrawing requires a published one; both are
 * conflicts otherwise. {@code download} returns the stored file path — the file
 * itself is uploaded/stored by the documents module, so no PDF is generated
 * here.
 */
@Service
@Transactional(readOnly = true)
public class TaxCertificateServiceImpl implements TaxCertificateService {

    private static final String IMPORTED = "IMPORTED";
    private static final String AUTHENTICATED = "AUTHENTICATED";
    private static final String PUBLISHED = "PUBLISHED";
    private static final String WITHDRAWN = "WITHDRAWN";

    private final TaxCertificateRepository repository;

    public TaxCertificateServiceImpl(TaxCertificateRepository repository) {
        this.repository = repository;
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
        return certificates.stream().map(PayrollMapper::certificate).toList();
    }

    @Override
    public List<TaxCertificateResponse> listMyTaxCertificates(String tenantId, String employeeId) {
        // Direct employee-scoped finder: delegating with financialYear=null
        // compiled the derived query to `financial_year IS NULL` (always empty).
        String tenant = PayrollMapper.tenant(tenantId);
        return repository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(tenant, employeeId)
                .stream().map(PayrollMapper::certificate).toList();
    }

    @Override
    @Transactional
    public TaxCertificateResponse importTaxCertificate(String tenantId, String actorEmail,
                                                       TaxCertificateImportRequest request) {
        String tenant = PayrollMapper.tenant(tenantId);
        String employee = PayrollMapper.trimToNull(request.employeeId());
        String financialYear = PayrollMapper.trimToNull(request.financialYear());
        if (employee == null || financialYear == null) {
            throw PayrollMapper.invalid("Employee and financial year are required.");
        }
        TaxCertificate certificate = new TaxCertificate();
        certificate.setTenantId(tenant);
        certificate.setEmployeeId(employee);
        certificate.setFinancialYear(financialYear);
        certificate.setFormNumber("16");
        certificate.setStatus(IMPORTED);
        certificate.setIsDuplicate(Boolean.TRUE.equals(request.isDuplicate()));
        certificate.setAnnexureIByThisEmployer(Boolean.TRUE.equals(request.annexureIByThisEmployer()));
        certificate.setSupersedesId(PayrollMapper.trimToNull(request.supersedesId()));
        certificate.setFileName(PayrollMapper.trimToNull(request.fileName()));
        certificate.setMimeType(PayrollMapper.trimToNull(request.mimeType()));
        certificate.setSizeBytes(request.sizeBytes());
        certificate.setCreatedByEmail(PayrollMapper.trimToNull(actorEmail));
        return PayrollMapper.certificate(repository.save(certificate));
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
        return PayrollMapper.certificate(repository.save(certificate));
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
        return PayrollMapper.certificate(repository.save(certificate));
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
        return PayrollMapper.certificate(repository.save(certificate));
    }

    @Override
    public String downloadTaxCertificate(String tenantId, String employeeId, String certificateId) {
        TaxCertificate certificate = find(tenantId, certificateId);
        if (employeeId != null && !employeeId.isBlank() && !employeeId.equals(certificate.getEmployeeId())) {
            throw PayrollMapper.notFound("Tax certificate");
        }
        if (!PUBLISHED.equals(certificate.getStatus())) {
            throw PayrollMapper.conflict("This certificate is not published yet.");
        }
        String path = PayrollMapper.trimToNull(certificate.getStoragePath());
        if (path == null) {
            throw PayrollMapper.notFound("Certificate file");
        }
        return path;
    }

    private TaxCertificate find(String tenantId, String certificateId) {
        return repository.findByTenantIdAndIdAndDeletedAtIsNull(PayrollMapper.tenant(tenantId), certificateId)
                .orElseThrow(() -> PayrollMapper.notFound("Tax certificate"));
    }
}
