package com.casestudy.invoiceapp.prapp;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class PrAppConfig {

    /**
     * Short timeouts so a down pr-app fails the invoice write fast rather
     * than hanging it — see docs/DESIGN.md's "fail closed but fast" posture.
     */
    @Bean
    public RestClient prAppRestClient(
            @Value("${pr-app.base-url}") String baseUrl,
            @Value("${internal.api-key}") String internalApiKey
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(2000);
        requestFactory.setReadTimeout(2000);

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader("X-Internal-Api-Key", internalApiKey)
                .build();
    }
}