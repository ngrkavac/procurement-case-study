package com.casestudy.invoiceapp.invoice;

import com.casestudy.invoiceapp.auth.CurrentUserFilter;
import com.casestudy.invoiceapp.invoice.dto.InvoiceSummaryDto;
import com.casestudy.invoiceapp.invoice.dto.InvoiceUpdateDto;
import com.casestudy.invoiceapp.prapp.PrAppClient;
import com.casestudy.invoiceapp.prapp.PrAppUnavailableException;
import com.casestudy.invoiceapp.prapp.PrSummaryDto;
import com.casestudy.invoiceapp.user.User;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/invoice")
public class InvoiceController {

    private static final Set<String> VALID_STATUSES = Set.of("created", "prepaid", "paid");

    private final InvoiceRepository invoices;
    private final PrAppClient prAppClient;

    public InvoiceController(InvoiceRepository invoices, PrAppClient prAppClient) {
        this.invoices = invoices;
        this.prAppClient = prAppClient;
    }

    @GetMapping
    public List<InvoiceSummaryDto> list(HttpServletRequest req) {
        requireFinance(req);
        return invoices.findAllSummaries();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<InvoiceSummaryDto> create(
            HttpServletRequest req,
            @RequestParam("invoice_number") String invoiceNumber,
            @RequestParam("supplier") String supplier,
            @RequestParam(value = "purchase_request_number", required = false) String purchaseRequestNumber,
            @RequestParam("invoice_sum") BigDecimal invoiceSum,
            @RequestParam(value = "invoice_sum_paid", required = false) BigDecimal invoiceSumPaid,
            @RequestParam(value = "invoice_status", defaultValue = "created") String invoiceStatus,
            @RequestParam(value = "attachment", required = false) MultipartFile attachment
    ) throws IOException {
        User user = requireFinance(req);
        requireValidStatus(invoiceStatus);
        PrSummaryDto linkedPr = validatePurchaseRequestNumber(purchaseRequestNumber);

        Invoice inv = new Invoice();
        inv.setInvoiceNumber(invoiceNumber);
        inv.setSupplier(linkedPr != null ? linkedPr.supplierName() : supplier);
        inv.setPurchaseRequestNumber(purchaseRequestNumber);
        inv.setInvoiceSum(invoiceSum);
        inv.setInvoiceSumPaid(invoiceSumPaid == null ? BigDecimal.ZERO : invoiceSumPaid);
        inv.setInvoiceStatus(invoiceStatus);
        inv.setUploadedBy(user.getUsername());
        if (attachment != null && !attachment.isEmpty()) {
            inv.setAttachmentBytes(attachment.getBytes());
            inv.setAttachmentFilename(attachment.getOriginalFilename());
            inv.setAttachmentContentType(attachment.getContentType());
        }
        invoices.save(inv);
        return ResponseEntity.status(HttpStatus.CREATED).body(toSummary(inv));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public InvoiceSummaryDto update(HttpServletRequest req,
                                    @PathVariable Long id,
                                    @RequestBody InvoiceUpdateDto body) {
        requireFinance(req);
        Invoice inv = invoices.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found"));

        PrSummaryDto linkedPr = null;
        if (body.purchaseRequestNumber != null) linkedPr = validatePurchaseRequestNumber(body.purchaseRequestNumber);

        if (body.invoiceNumber != null)         inv.setInvoiceNumber(body.invoiceNumber);
        if (linkedPr != null) {
            // A newly-supplied, valid PR code is authoritative over any
            // free-text supplier the client sent alongside it.
            inv.setSupplier(linkedPr.supplierName());
        } else if (body.supplier != null) {
            inv.setSupplier(body.supplier);
        }
        if (body.purchaseRequestNumber != null) inv.setPurchaseRequestNumber(body.purchaseRequestNumber);
        if (body.invoiceSum != null)            inv.setInvoiceSum(body.invoiceSum);
        if (body.invoiceSumPaid != null)        inv.setInvoiceSumPaid(body.invoiceSumPaid);
        if (body.invoiceStatus != null) {
            requireValidStatus(body.invoiceStatus);
            inv.setInvoiceStatus(body.invoiceStatus);
        }
        invoices.save(inv);
        return toSummary(inv);
    }

    @GetMapping("/purchase-requests/{code}")
    public PrSummaryDto lookupPurchaseRequest(HttpServletRequest req, @PathVariable String code) {
        requireFinance(req);
        try {
            return prAppClient.findByCode(code)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase request not found"));
        } catch (PrAppUnavailableException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "pr-app is unreachable");
        }
    }

    @GetMapping("/{id}/attachment")
    public ResponseEntity<byte[]> download(HttpServletRequest req, @PathVariable Long id) {
        requireFinance(req);
        Invoice inv = invoices.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found"));
        if (inv.getAttachmentBytes() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No attachment");
        }
        String filename = inv.getAttachmentFilename() != null ? inv.getAttachmentFilename() : "invoice.pdf";
        String contentType = inv.getAttachmentContentType() != null ? inv.getAttachmentContentType() : MediaType.APPLICATION_PDF_VALUE;
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, contentType)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(inv.getAttachmentBytes());
    }

    // ---------- helpers ----------

    private static User requireFinance(HttpServletRequest req) {
        User user = CurrentUserFilter.currentUser(req);
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        if (!"finance".equals(user.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Requires role: finance");
        }
        return user;
    }

    private static void requireValidStatus(String status) {
        if (!VALID_STATUSES.contains(status)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid status — expected one of: created, prepaid, paid"
            );
        }
    }

    /**
     * Returns the resolved PR summary so callers can also cross-check/fill
     * fields derived from it (e.g. supplier), or null if no code was given.
     */
    private PrSummaryDto validatePurchaseRequestNumber(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        try {
            return prAppClient.findByCode(code)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Purchase request '" + code + "' not found"
                    ));
        } catch (PrAppUnavailableException e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Could not validate purchase request — pr-app is unreachable"
            );
        }
    }

    private static InvoiceSummaryDto toSummary(Invoice i) {
        return new InvoiceSummaryDto(
                i.getId(), i.getInvoiceNumber(), i.getSupplier(), i.getPurchaseRequestNumber(),
                i.getInvoiceSum(), i.getInvoiceSumPaid(), i.getInvoiceStatus(),
                i.getAttachmentFilename(), i.getUploadedBy(), i.getCreatedAt(), i.getUpdatedAt()
        );
    }
}
