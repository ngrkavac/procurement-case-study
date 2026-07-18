package com.casestudy.invoiceapp.internalapi;

import com.casestudy.invoiceapp.invoice.InvoiceRepository;
import com.casestudy.invoiceapp.invoice.dto.InvoiceSummaryDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Service-to-service endpoints, guarded by a shared internal API key instead
 * of the {@code invoice_token} session cookie. Called by pr-app-back, not by
 * any browser.
 */
@RestController
@RequestMapping("/internal/invoices")
public class InternalInvoiceController {

    private final InvoiceRepository invoices;
    private final String internalApiKey;

    public InternalInvoiceController(
            InvoiceRepository invoices,
            @Value("${internal.api-key}") String internalApiKey
    ) {
        this.invoices = invoices;
        this.internalApiKey = internalApiKey;
    }

    @GetMapping
    public List<InvoiceSummaryDto> findByPurchaseRequestNumber(
            @RequestHeader(value = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestParam String purchaseRequestNumber
    ) {
        requireInternalKey(apiKey);
        return invoices.findSummariesByPurchaseRequestNumber(purchaseRequestNumber);
    }

    private void requireInternalKey(String apiKey) {
        if (internalApiKey == null || internalApiKey.isBlank() || !internalApiKey.equals(apiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal API key");
        }
    }
}