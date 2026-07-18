package com.casestudy.invoiceapp.prapp;

import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;

/**
 * Calls pr-app-back's internal, API-key-guarded PR lookup endpoint.
 * Distinguishes "not found" ({@link Optional#empty()}) from "pr-app is
 * unreachable" ({@link PrAppUnavailableException}) so callers can apply the
 * fail-closed-but-fast posture described in docs/DESIGN.md.
 */
@Component
public class PrAppClient {

    private final RestClient restClient;

    public PrAppClient(RestClient prAppRestClient) {
        this.restClient = prAppRestClient;
    }

    public Optional<PrSummaryDto> findByCode(String requestCode) {
        try {
            PrSummaryDto pr = restClient.get()
                    .uri("/internal/purchase-requests/by-code/{code}", requestCode)
                    .retrieve()
                    .body(PrSummaryDto.class);
            return Optional.ofNullable(pr);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (RestClientException e) {
            throw new PrAppUnavailableException("Could not reach pr-app for PR lookup", e);
        }
    }
}