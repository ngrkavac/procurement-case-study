package com.casestudy.invoiceapp.internalapi;

import com.casestudy.invoiceapp.auth.SessionRepository;
import com.casestudy.invoiceapp.invoice.InvoiceRepository;
import com.casestudy.invoiceapp.invoice.dto.InvoiceSummaryDto;
import com.casestudy.invoiceapp.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InternalInvoiceController.class)
@TestPropertySource(properties = "internal.api-key=test-internal-key")
class InternalInvoiceControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private InvoiceRepository invoiceRepository;

    // CurrentUserFilter is picked up automatically by @WebMvcTest (it's a
    // registered Filter bean) even though this endpoint doesn't use it.
    @MockBean
    private SessionRepository sessionRepository;

    @MockBean
    private UserRepository userRepository;

    @Test
    void returnsMatchingInvoices() throws Exception {
        InvoiceSummaryDto summary = new InvoiceSummaryDto(
                1L, "INV-1", "Acme", "PR-1",
                BigDecimal.TEN, BigDecimal.ZERO, "created",
                null, "finadmin", Instant.now(), Instant.now()
        );
        when(invoiceRepository.findSummariesByPurchaseRequestNumber("PR-1"))
                .thenReturn(List.of(summary));

        mockMvc.perform(get("/internal/invoices")
                        .param("purchaseRequestNumber", "PR-1")
                        .header("X-Internal-Api-Key", "test-internal-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].invoice_number").value("INV-1"));
    }

    @Test
    void returnsEmptyListForPrWithNoInvoices() throws Exception {
        when(invoiceRepository.findSummariesByPurchaseRequestNumber("PR-2"))
                .thenReturn(List.of());

        mockMvc.perform(get("/internal/invoices")
                        .param("purchaseRequestNumber", "PR-2")
                        .header("X-Internal-Api-Key", "test-internal-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void rejectsMissingApiKey() throws Exception {
        mockMvc.perform(get("/internal/invoices").param("purchaseRequestNumber", "PR-1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsWrongApiKey() throws Exception {
        mockMvc.perform(get("/internal/invoices")
                        .param("purchaseRequestNumber", "PR-1")
                        .header("X-Internal-Api-Key", "wrong-key"))
                .andExpect(status().isUnauthorized());
    }
}