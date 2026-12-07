package com.app.expiry_system.suggestion.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Client for the Ministry of Commerce (Department of Internal Trade) public price API.
 * Free, no API key, updated every business day. The product list comes from {@link MarketProductCatalog}.
 * The API is slow (often 20-45 s per call) and returns 500 under concurrent calls, so prices are fetched
 * one at a time by {@link MarketPriceRefreshScheduler} and read from the database during user requests.
 */
@Component
public class MarketPriceClient {

    public static final ZoneId BANGKOK = ZoneId.of("Asia/Bangkok");

    private static final int PRICE_LOOKBACK_DAYS = 7;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final Map<String, Optional<MarketPrice>> priceCache = new ConcurrentHashMap<>();

    public MarketPriceClient(@Value("${app.market-price.base-url}") String baseUrl,
                             @Value("${app.market-price.timeout:60s}") Duration timeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(10));
        requestFactory.setReadTimeout(timeout);
        this.restClient = RestClient.builder()
                .baseUrl(trimTrailingSlash(baseUrl))
                .requestFactory(requestFactory)
                .build();
        this.objectMapper = new ObjectMapper();
    }

    /**
     * Latest price within the last week. Cached per product per day.
     */
    public Optional<MarketPrice> getLatestPrice(String productId) {
        LocalDate today = LocalDate.now(BANGKOK);
        String cacheKey = productId + "|" + today;
        Optional<MarketPrice> cached = priceCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        Optional<MarketPrice> price = fetchLatestPrice(productId, today);
        priceCache.put(cacheKey, price);
        return price;
    }

    private Optional<MarketPrice> fetchLatestPrice(String productId, LocalDate today) {
        try {
            JsonNode root = objectMapper.readTree(restClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/gis-product-prices")
                            .queryParam("product_id", productId)
                            .queryParam("from_date", today.minusDays(PRICE_LOOKBACK_DAYS))
                            .queryParam("to_date", today)
                            .build())
                    .retrieve()
                    .body(String.class));

            JsonNode priceList = root.path("price_list");
            if (root.path("product_id").asText("").isBlank() || !priceList.isArray() || priceList.isEmpty()) {
                return Optional.empty();
            }

            JsonNode latest = priceList.get(priceList.size() - 1);
            return Optional.of(new MarketPrice(
                    productId,
                    root.path("product_name").asText(""),
                    root.path("unit").asText(""),
                    latest.path("price_min").decimalValue(),
                    latest.path("price_max").decimalValue(),
                    LocalDate.parse(latest.path("date").asText().substring(0, 10))
            ));
        } catch (Exception exception) {
            throw new IllegalArgumentException("Market price request failed: " + exception.getMessage());
        }
    }

    private String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "https://dataapi.moc.go.th";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    /**
     * @param unit price unit as returned by the API, e.g. "บาท/กก.", "บาท/ฟอง"
     */
    public record MarketPrice(String productId, String productName, String unit,
                              BigDecimal priceMin, BigDecimal priceMax, LocalDate priceDate) {
    }
}
