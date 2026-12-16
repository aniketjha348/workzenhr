package com.workzenhr.modules.payroll.application;

/**
 * Streaming-download outcome for a tax certificate (Task 12): the stored
 * file name/media type from the certificate row plus the bytes already
 * read through {@code ObjectStoragePort}, so the controller can stream
 * them with the document download header set without a second storage
 * round-trip.
 */
public record TaxCertificateDownloadResult(String fileName, String mimeType, long sizeBytes, byte[] bytes) {
}
