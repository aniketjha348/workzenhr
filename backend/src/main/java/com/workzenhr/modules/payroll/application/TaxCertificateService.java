package com.workzenhr.modules.payroll.application;

import java.util.List;

public interface TaxCertificateService {

    List<TaxCertificateResponse> listTaxCertificates(String tenantId, String financialYear, String employeeId, String status);

    List<TaxCertificateResponse> listMyTaxCertificates(String tenantId, String employeeId);

    TaxCertificateResponse importTaxCertificate(String tenantId, String actorEmail, TaxCertificateImportRequest request);

    TaxCertificateResponse authenticateTaxCertificate(String tenantId, String actorEmail, String certificateId, TaxCertificateAuthenticateRequest request);

    TaxCertificateResponse publishTaxCertificate(String tenantId, String actorEmail, String certificateId);

    TaxCertificateResponse withdrawTaxCertificate(String tenantId, String actorEmail, String certificateId);

    String downloadTaxCertificate(String tenantId, String employeeId, String certificateId);

}
