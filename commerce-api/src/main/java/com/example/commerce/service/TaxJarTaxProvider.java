package com.example.commerce.service;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "app.tax.provider", havingValue = "taxjar")
public class TaxJarTaxProvider implements TaxProvider {

    private final String apiToken;
    private final URI endpoint;
    private final String originCountry;
    private final String originRegion;
    private final String originPostalCode;
    private final String originCity;
    private final String originStreet;
    private final HttpClient httpClient;
    private final JsonMapper jsonMapper;

    public TaxJarTaxProvider(
        JsonMapper jsonMapper,
        @Value("${app.taxjar.api-token:}") String apiToken,
        @Value("${app.taxjar.endpoint:https://api.taxjar.com/v2/taxes}") String endpoint,
        @Value("${app.taxjar.origin-country:}") String originCountry,
        @Value("${app.taxjar.origin-region:}") String originRegion,
        @Value("${app.taxjar.origin-postal-code:}") String originPostalCode,
        @Value("${app.taxjar.origin-city:}") String originCity,
        @Value("${app.taxjar.origin-street:}") String originStreet
    ) {
        this.jsonMapper = jsonMapper;
        this.apiToken = requireValue(apiToken, "TaxJar API token");
        this.endpoint = URI.create(endpoint);
        this.originCountry = requireValue(originCountry, "TaxJar origin country");
        this.originRegion = requireValue(originRegion, "TaxJar origin region/state");
        this.originPostalCode = requireValue(originPostalCode, "TaxJar origin postal code");
        this.originCity = requireValue(originCity, "TaxJar origin city");
        this.originStreet = originStreet == null ? "" : originStreet.trim();
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public TaxQuote calculate(TaxRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("from_country", originCountry);
        body.put("from_state", originRegion);
        body.put("from_zip", originPostalCode);
        body.put("from_city", originCity);
        if (!originStreet.isBlank()) body.put("from_street", originStreet);
        body.put("to_country", request.country());
        body.put("to_state", request.region());
        body.put("to_zip", request.postalCode());
        body.put("to_city", request.city());
        body.put("to_street", request.street());
        body.put("amount", request.taxableMerchandiseAmount());
        body.put("shipping", request.shippingAmount());

        try {
            HttpRequest httpRequest = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Token token=" + apiToken)
                .header("Content-Type", "application/json")
                .header("x-api-version", "2022-01-01")
                .POST(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(body)))
                .build();
            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new TaxProviderException("Tax service could not calculate checkout tax.", null);
            }
            JsonNode tax = jsonMapper.readTree(response.body()).path("tax");
            JsonNode amount = tax.path("amount_to_collect");
            JsonNode rate = tax.path("rate");
            if (!amount.isNumber() || !rate.isNumber()) {
                throw new TaxProviderException("Tax service returned an invalid tax quote.", null);
            }
            return new TaxQuote(amount.decimalValue(), rate.decimalValue());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new TaxProviderException("Tax service request was interrupted.", ex);
        } catch (TaxProviderException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new TaxProviderException("Tax service could not calculate checkout tax.", ex);
        }
    }

    private String requireValue(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(label + " must be configured when TaxJar is enabled");
        }
        return value.trim();
    }
}