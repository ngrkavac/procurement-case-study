package com.casestudy.invoiceapp.prapp;

/**
 * Mirrors pr-app-back's {@code PurchaseRequestSummaryOut} shape. Field names
 * are camelCase in Java; Jackson maps them to/from snake_case JSON via the
 * global property naming strategy in application.yml, matching what pr-app's
 * internal endpoint actually sends.
 */
public record PrSummaryDto(
        Long id,
        String requestCode,
        String requestName,
        String supplierName,
        String supplierEmail,
        String requestApprovalStatus
) {
}