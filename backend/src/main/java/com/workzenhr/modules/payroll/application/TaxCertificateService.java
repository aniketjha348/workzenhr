package com.workzenhr.modules.payroll.application;

import java.util.List;

public interface TaxCertificateService {

    List<TaxCertificateResponse> listTaxCertificates(String tenantId, String financialYear, String employeeId, String status);

    List<TaxCertificateResponse> listMyTaxCertificates(String tenantId, String employeeId);

    /**
     * Import the official TRACES PDF bytes (Task 12): the controller
     * supplies the multipart {@code file} bytes and the form fields; the
     * service sniffs the PDF magic, stores the bytes via the foundation
     * object-storage port, and persists the certificate row (form number
     * derived from the financial year). File name, mime type and size are
     * server-derived from the uploaded bytes, never client-asserted.
     */
    TaxCertificateResponse importTaxCertificate(String tenantId, String actorEmail, String employeeId,
                                                String financialYear, Boolean isDuplicate,
                                                Boolean annexureIByThisEmployer, String supersedesId,
                                                String fileName, byte[] content);

    TaxCertificateResponse authenticateTaxCertificate(String tenantId, String actorEmail, String certificateId, TaxCertificateAuthenticateRequest request);

    TaxCertificateResponse publishTaxCertificate(String tenantId, String actorEmail, String certificateId);

    TaxCertificateResponse withdrawTaxCertificate(String tenantId, String actorEmail, String certificateId);

    /**
     * Download a certificate's bytes for streaming. {@code effectiveEmployeeId}
     * is the AUTHORIZED scope computed by the controller: {@code null} =
     * privileged workspace scope ({@code payroll:read_all}/{@code *}, any
     * employee, any status — Task 12 Q1 widening), non-null = self scope
     * (own certificates only, {@code PUBLISHED} only, everything else 404/409).
     */
    TaxCertificateDownloadResult downloadTaxCertificate(String tenantId, String effectiveEmployeeId, String certificateId);

}
