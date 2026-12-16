package com.workzenhr.modules.payroll.application;

import java.time.LocalDateTime;

public record TaxCertificateAuthenticateRequest(String authenticationMethod, String signatoryName, String controlNumber, LocalDateTime tracesDownloadedAt) {
}
