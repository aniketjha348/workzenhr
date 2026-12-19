package com.workzenhr.modules.expenses.application;

/** Bytes + metadata for an inline receipt response. */
public record ExpenseReceiptDownload(byte[] content, String mimeType, String fileName) {
}
