package com.casestudy.invoiceapp.invoice;

import com.casestudy.invoiceapp.auth.InvoiceSession;
import com.casestudy.invoiceapp.auth.SessionRepository;
import com.casestudy.invoiceapp.prapp.PrAppClient;
import com.casestudy.invoiceapp.prapp.PrAppUnavailableException;
import com.casestudy.invoiceapp.prapp.PrSummaryDto;
import com.casestudy.invoiceapp.user.User;
import com.casestudy.invoiceapp.user.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The new PR-code validation on write is the highest-risk surface added by
 * this pass — these are the first controller tests in invoice-app/back.
 */
@WebMvcTest(InvoiceController.class)
class InvoiceControllerTests {

    private static final String TOKEN = "test-token";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private InvoiceRepository invoiceRepository;

    @MockBean
    private PrAppClient prAppClient;

    // CurrentUserFilter is picked up automatically by @WebMvcTest (it's a
    // registered Filter bean) and needs these to resolve the logged-in user.
    @MockBean
    private SessionRepository sessionRepository;

    @MockBean
    private UserRepository userRepository;

    @BeforeEach
    void authenticateAsFinance() {
        User financeUser = new User();
        ReflectionTestUtils.setField(financeUser, "id", 1L);
        ReflectionTestUtils.setField(financeUser, "username", "finadmin");
        ReflectionTestUtils.setField(financeUser, "role", "finance");

        when(sessionRepository.findById(TOKEN)).thenReturn(Optional.of(new InvoiceSession(TOKEN, 1L)));
        when(userRepository.findById(1L)).thenReturn(Optional.of(financeUser));
    }

    @Test
    void createRejectsUnknownPurchaseRequestCode() throws Exception {
        when(prAppClient.findByCode("PR-999")).thenReturn(Optional.empty());

        mockMvc.perform(multipart("/invoice")
                        .param("invoice_number", "INV-1")
                        .param("supplier", "Acme")
                        .param("purchase_request_number", "PR-999")
                        .param("invoice_sum", "100.00")
                        .cookie(new Cookie("invoice_token", TOKEN)))
                .andExpect(status().isBadRequest());

        verify(invoiceRepository, never()).save(any());
    }

    @Test
    void createAcceptsValidPurchaseRequestCode() throws Exception {
        when(prAppClient.findByCode("PR-1")).thenReturn(Optional.of(
                new PrSummaryDto(1L, "PR-1", "Laptops", "Acme", "sales@acme.test", "approved")));

        mockMvc.perform(multipart("/invoice")
                        .param("invoice_number", "INV-1")
                        .param("supplier", "Acme")
                        .param("purchase_request_number", "PR-1")
                        .param("invoice_sum", "100.00")
                        .cookie(new Cookie("invoice_token", TOKEN)))
                .andExpect(status().isCreated());

        verify(invoiceRepository).save(any());
    }

    @Test
    void createFailsSafelyWhenPrAppUnreachable() throws Exception {
        when(prAppClient.findByCode("PR-1"))
                .thenThrow(new PrAppUnavailableException("down", new RuntimeException("boom")));

        mockMvc.perform(multipart("/invoice")
                        .param("invoice_number", "INV-1")
                        .param("supplier", "Acme")
                        .param("purchase_request_number", "PR-1")
                        .param("invoice_sum", "100.00")
                        .cookie(new Cookie("invoice_token", TOKEN)))
                .andExpect(status().isServiceUnavailable());

        verify(invoiceRepository, never()).save(any());
    }

    @Test
    void createOverridesSupplierFromLinkedPurchaseRequest() throws Exception {
        when(prAppClient.findByCode("PR-1")).thenReturn(Optional.of(
                new PrSummaryDto(1L, "PR-1", "Laptops", "Acme Corp", "sales@acme.test", "approved")));

        // Client sends a stale/mismatched free-text supplier alongside a
        // valid PR code — the PR's supplier name must win.
        mockMvc.perform(multipart("/invoice")
                        .param("invoice_number", "INV-1")
                        .param("supplier", "Some Other Name")
                        .param("purchase_request_number", "PR-1")
                        .param("invoice_sum", "100.00")
                        .cookie(new Cookie("invoice_token", TOKEN)))
                .andExpect(status().isCreated());

        verify(invoiceRepository).save(argThat(inv -> "Acme Corp".equals(inv.getSupplier())));
    }

    @Test
    void updateOverridesSupplierWhenLinkingValidPurchaseRequest() throws Exception {
        Invoice existing = new Invoice();
        existing.setInvoiceNumber("INV-1");
        existing.setSupplier("Old Supplier");
        existing.setInvoiceSum(java.math.BigDecimal.TEN);
        when(invoiceRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(prAppClient.findByCode("PR-1")).thenReturn(Optional.of(
                new PrSummaryDto(1L, "PR-1", "Laptops", "Acme Corp", "sales@acme.test", "approved")));

        mockMvc.perform(put("/invoice/1")
                        .contentType("application/json")
                        .content("{\"purchase_request_number\":\"PR-1\",\"supplier\":\"Ignored Name\"}")
                        .cookie(new Cookie("invoice_token", TOKEN)))
                .andExpect(status().isOk());

        verify(invoiceRepository).save(argThat(inv -> "Acme Corp".equals(inv.getSupplier())));
    }

    @Test
    void updateRejectsUnknownPurchaseRequestCode() throws Exception {
        Invoice existing = new Invoice();
        existing.setInvoiceNumber("INV-1");
        existing.setSupplier("Acme");
        existing.setInvoiceSum(java.math.BigDecimal.TEN);
        when(invoiceRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(prAppClient.findByCode("PR-999")).thenReturn(Optional.empty());

        mockMvc.perform(put("/invoice/1")
                        .contentType("application/json")
                        .content("{\"purchase_request_number\":\"PR-999\"}")
                        .cookie(new Cookie("invoice_token", TOKEN)))
                .andExpect(status().isBadRequest());

        verify(invoiceRepository, never()).save(any());
    }
}