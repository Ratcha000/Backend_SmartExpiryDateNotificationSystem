package com.app.expiry_system.suggestion;

import com.app.expiry_system.common.exception.ForbiddenException;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.auth.entity.UserRole;
import com.app.expiry_system.auth.repository.AppUserRepository;
import com.app.expiry_system.restaurant.entity.Restaurant;
import com.app.expiry_system.restaurant.repository.RestaurantRepository;
import com.app.expiry_system.suggestion.dto.MenuCostItemResponse;
import com.app.expiry_system.suggestion.dto.MenuCostRequest;
import com.app.expiry_system.suggestion.dto.MenuCostResponse;
import com.app.expiry_system.suggestion.entity.IngredientPriceMapping;
import com.app.expiry_system.suggestion.entity.MatchSource;
import com.app.expiry_system.suggestion.entity.MarketPriceSnapshot;
import com.app.expiry_system.suggestion.repository.IngredientPriceMappingRepository;
import com.app.expiry_system.suggestion.repository.MarketPriceSnapshotRepository;
import com.app.expiry_system.suggestion.service.KkuAiClient;
import com.app.expiry_system.suggestion.service.MarketPriceClient;
import com.app.expiry_system.suggestion.service.MarketPriceClient.MarketPrice;
import com.app.expiry_system.suggestion.service.MenuCostService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
        "app.market-price.refresh-on-startup=false",
        "app.market-price.retry-in-background=false"
})
@ActiveProfiles("dev")
@Transactional
class MenuCostServiceIntegrationTest {

    private static final LocalDate PRICE_DATE = LocalDate.of(2026, 10, 8);

    @Autowired
    private MenuCostService menuCostService;

    @Autowired
    private IngredientPriceMappingRepository mappingRepository;

    @Autowired
    private MarketPriceSnapshotRepository snapshotRepository;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private RestaurantRepository restaurantRepository;

    private AppUser employee;
    private Restaurant restaurant;

    @BeforeEach
    void setUp() {
        FakeMarketPriceClient.reset();
        FakeKkuAiClient.reset();

        restaurant = new Restaurant();
        restaurant.setName("Cost Test Kitchen");
        restaurant.setManagerId("manager-seed");
        restaurant = restaurantRepository.save(restaurant);

        employee = new AppUser();
        employee.setEmail("cost-employee@test.com");
        employee.setPasswordHash("hash");
        employee.setDisplayName("Employee");
        employee.setRole(UserRole.EMPLOYEE);
        employee.setRestaurantId(restaurant.getId());
        employee = appUserRepository.save(employee);
    }

    @Test
    void estimateCost_shouldPriceSubstringMatchAndUseMinimumPurchaseQuantity() {
        MenuCostResponse response = menuCostService.estimateCost(request("ไข่ไก่", "มะนาว"), employee);

        MenuCostItemResponse egg = item(response, "ไข่ไก่");
        assertEquals(MenuCostItemResponse.STATUS_PRICED, egg.getStatus());
        assertEquals("P11025", egg.getProductId());
        assertEquals("ฟอง", egg.getUnit());
        assertEquals(0, new BigDecimal("10").compareTo(egg.getQuantity()));
        assertEquals(new BigDecimal("51.00"), egg.getPriceMin());
        assertEquals(new BigDecimal("53.00"), egg.getPriceMax());
        assertEquals(new BigDecimal("52.00"), egg.getEstimatedCost());
        assertEquals(PRICE_DATE, egg.getPriceDate());
        assertEquals(MenuCostItemResponse.SOURCE_LIVE, egg.getPriceSource());
        assertTrue(snapshotRepository.findById("P11025").isPresent());

        MenuCostItemResponse lime = item(response, "มะนาว");
        assertEquals("กก.", lime.getUnit());
        assertEquals(0, BigDecimal.ONE.compareTo(lime.getQuantity()));
        assertEquals(new BigDecimal("70.00"), lime.getEstimatedCost());

        assertEquals(new BigDecimal("111.00"), response.getTotalMin());
        assertEquals(new BigDecimal("133.00"), response.getTotalMax());
        assertEquals(new BigDecimal("122.00"), response.getTotalEstimated());
        assertEquals(2, response.getPricedCount());
        assertTrue(response.getUnpricedIngredients().isEmpty());
        assertEquals(0, FakeKkuAiClient.calls);

        IngredientPriceMapping mapping = mappingRepository.findByIngredientNameIn(List.of("ไข่ไก่")).getFirst();
        assertEquals(MatchSource.SUBSTRING, mapping.getMatchSource());
    }

    @Test
    void estimateCost_shouldMatchWithAiAndListUnpricedIngredients() {
        FakeKkuAiClient.response = """
                {"matches": [
                  {"ingredientName": "อกไก่", "productId": "P11012"},
                  {"ingredientName": "น้ำปลา", "productId": null}
                ]}
                """;

        MenuCostResponse response = menuCostService.estimateCost(request("อกไก่", "น้ำปลา"), employee);

        MenuCostItemResponse chicken = item(response, "อกไก่");
        assertEquals(MenuCostItemResponse.STATUS_PRICED, chicken.getStatus());
        assertEquals("P11012", chicken.getProductId());
        assertEquals(new BigDecimal("87.50"), chicken.getEstimatedCost());

        assertEquals(1, response.getItems().size());
        assertEquals(List.of("น้ำปลา"), response.getUnpricedIngredients());
        assertNull(mappingRepository.findByIngredientNameIn(List.of("น้ำปลา")).getFirst().getProductId());
        assertEquals(new BigDecimal("87.50"), response.getTotalEstimated());
        assertEquals(1, FakeKkuAiClient.calls);
    }

    @Test
    void estimateCost_secondCallShouldUseSavedMappingWithoutAi() {
        FakeKkuAiClient.response = """
                {"matches": [
                  {"ingredientName": "อกไก่", "productId": "P11012"},
                  {"ingredientName": "น้ำปลา", "productId": null}
                ]}
                """;
        menuCostService.estimateCost(request("อกไก่", "น้ำปลา"), employee);
        FakeKkuAiClient.calls = 0;

        MenuCostResponse response = menuCostService.estimateCost(request("อกไก่", "น้ำปลา"), employee);

        assertEquals(0, FakeKkuAiClient.calls);
        assertEquals(MenuCostItemResponse.STATUS_PRICED, item(response, "อกไก่").getStatus());
        assertEquals(List.of("น้ำปลา"), response.getUnpricedIngredients());
    }

    @Test
    void estimateCost_shouldRejectAiProductIdNotInCatalogAndNotSaveIt() {
        FakeKkuAiClient.response = """
                {"matches": [{"ingredientName": "อกไก่", "productId": "P99999"}]}
                """;

        MenuCostResponse response = menuCostService.estimateCost(request("อกไก่"), employee);

        assertTrue(response.getItems().isEmpty());
        assertEquals(List.of("อกไก่"), response.getUnpricedIngredients());
        assertTrue(mappingRepository.findByIngredientNameIn(List.of("อกไก่")).isEmpty());
    }

    @Test
    void estimateCost_shouldNotFailOrSaveWhenAiFails() {
        FakeKkuAiClient.fail = true;

        MenuCostResponse response = menuCostService.estimateCost(request("อกไก่"), employee);

        assertTrue(response.getItems().isEmpty());
        assertEquals(List.of("อกไก่"), response.getUnpricedIngredients());
        assertTrue(mappingRepository.findByIngredientNameIn(List.of("อกไก่")).isEmpty());
    }

    @Test
    void estimateCost_shouldUseLastKnownPriceWhenPriceApiIsDown() {
        MarketPriceSnapshot snapshot = new MarketPriceSnapshot();
        snapshot.setProductId("P11025");
        snapshot.setProductName("ไข่ไก่ เบอร์ 0");
        snapshot.setUnit("บาท/ฟอง");
        snapshot.setPriceMin(new BigDecimal("4.90"));
        snapshot.setPriceMax(new BigDecimal("5.10"));
        snapshot.setPriceDate(LocalDate.of(2026, 10, 1));
        snapshot.setFetchedAt(Instant.now().minus(Duration.ofDays(3)));
        snapshotRepository.save(snapshot);
        FakeMarketPriceClient.priceFails = true;

        MenuCostResponse response = menuCostService.estimateCost(request("ไข่ไก่"), employee);

        MenuCostItemResponse egg = item(response, "ไข่ไก่");
        assertEquals(MenuCostItemResponse.STATUS_PRICED, egg.getStatus());
        assertEquals(MenuCostItemResponse.SOURCE_LAST_KNOWN, egg.getPriceSource());
        assertEquals(LocalDate.of(2026, 10, 1), egg.getPriceDate());
        assertEquals(new BigDecimal("50.00"), egg.getEstimatedCost());
        assertEquals(new BigDecimal("50.00"), response.getTotalEstimated());
    }

    @Test
    void estimateCost_shouldReportPriceUnavailableAndCallApiOnlyOnceWhenDown() {
        FakeMarketPriceClient.priceFails = true;

        MenuCostResponse response = menuCostService.estimateCost(request("ไข่ไก่", "มะนาว"), employee);

        assertTrue(response.getItems().isEmpty());
        assertEquals(1, FakeMarketPriceClient.priceCalls);
        assertEquals(new BigDecimal("0.00"), response.getTotalEstimated());
        assertEquals(List.of("ไข่ไก่", "มะนาว"), response.getUnpricedIngredients());
    }

    @Test
    void estimateCost_shouldUsePriceFetchedTodayWithoutCallingApi() {
        MarketPriceSnapshot snapshot = new MarketPriceSnapshot();
        snapshot.setProductId("P11025");
        snapshot.setProductName("ไข่ไก่ เบอร์ 0");
        snapshot.setUnit("บาท/ฟอง");
        snapshot.setPriceMin(new BigDecimal("4.90"));
        snapshot.setPriceMax(new BigDecimal("5.10"));
        snapshot.setPriceDate(PRICE_DATE);
        snapshot.setFetchedAt(Instant.now());
        snapshotRepository.save(snapshot);

        MenuCostResponse response = menuCostService.estimateCost(request("ไข่ไก่"), employee);

        MenuCostItemResponse egg = item(response, "ไข่ไก่");
        assertEquals(MenuCostItemResponse.STATUS_PRICED, egg.getStatus());
        assertEquals(MenuCostItemResponse.SOURCE_LIVE, egg.getPriceSource());
        assertEquals(new BigDecimal("50.00"), egg.getEstimatedCost());
        assertEquals(0, FakeMarketPriceClient.priceCalls);
    }

    @Test
    void refreshStoredPrices_shouldStorePricesOfMappedProductsAndSkipFailures() {
        FakeKkuAiClient.response = """
                {"matches": [
                  {"ingredientName": "อกไก่", "productId": "P11012"},
                  {"ingredientName": "น้ำปลา", "productId": null}
                ]}
                """;
        FakeMarketPriceClient.priceFails = true;
        menuCostService.estimateCost(request("อกไก่", "น้ำปลา", "ไข่ไก่"), employee);
        assertTrue(snapshotRepository.findById("P11012").isEmpty());
        FakeMarketPriceClient.reset();

        int refreshed = menuCostService.refreshStoredPrices();

        assertEquals(2, refreshed);
        assertEquals(2, FakeMarketPriceClient.priceCalls);
        assertEquals(0, new BigDecimal("85.00").compareTo(snapshotRepository.findById("P11012").orElseThrow().getPriceMin()));
        assertTrue(snapshotRepository.findById("P11025").isPresent());

        MenuCostResponse response = menuCostService.estimateCost(request("อกไก่", "ไข่ไก่"), employee);
        assertEquals(2, response.getPricedCount());
        assertEquals(2, FakeMarketPriceClient.priceCalls);
    }

    @Test
    void estimateCost_shouldRejectUserFromAnotherRestaurant() {
        MenuCostRequest request = request("ไข่ไก่");
        request.setRestaurantId("another-restaurant");

        assertThrows(ForbiddenException.class, () -> menuCostService.estimateCost(request, employee));
    }

    private MenuCostRequest request(String... missingIngredients) {
        MenuCostRequest request = new MenuCostRequest();
        request.setRestaurantId(restaurant.getId());
        request.setMenuName("Test menu");
        request.setMissingIngredients(List.of(missingIngredients));
        return request;
    }

    private MenuCostItemResponse item(MenuCostResponse response, String ingredientName) {
        return response.getItems().stream()
                .filter(item -> item.getIngredientName().equals(ingredientName))
                .findFirst()
                .orElseThrow();
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        @Primary
        MarketPriceClient marketPriceClient() {
            return new FakeMarketPriceClient();
        }

        @Bean
        @Primary
        KkuAiClient kkuAiClient() {
            return new FakeKkuAiClient();
        }
    }

    static class FakeMarketPriceClient extends MarketPriceClient {

        private static final Map<String, MarketPrice> PRICES = new HashMap<>(Map.of(
                "P11012", new MarketPrice("P11012", "ไก่สดชำแหละ เนื้ออก (เนื้อล้วน)", "บาท/กก.",
                        new BigDecimal("85.0"), new BigDecimal("90.0"), PRICE_DATE),
                "P11025", new MarketPrice("P11025", "ไข่ไก่ เบอร์ 0", "บาท/ฟอง",
                        new BigDecimal("5.1"), new BigDecimal("5.3"), PRICE_DATE),
                "P13043", new MarketPrice("P13043", "มะนาว เบอร์ 1-2", "บาท/กก.",
                        new BigDecimal("60.0"), new BigDecimal("80.0"), PRICE_DATE)
        ));

        static int priceCalls;
        static boolean priceFails;

        FakeMarketPriceClient() {
            super("http://localhost", Duration.ofSeconds(1));
        }

        static void reset() {
            priceCalls = 0;
            priceFails = false;
        }

        @Override
        public Optional<MarketPrice> getLatestPrice(String productId) {
            priceCalls++;
            if (priceFails) {
                throw new IllegalArgumentException("Market price request failed: timeout");
            }
            return Optional.ofNullable(PRICES.get(productId));
        }
    }

    static class FakeKkuAiClient extends KkuAiClient {

        static String response;
        static int calls;
        static boolean fail;

        FakeKkuAiClient() {
            super("http://localhost", "test-api-key", "test-model");
        }

        static void reset() {
            response = "{\"matches\": []}";
            calls = 0;
            fail = false;
        }

        @Override
        public String completeJson(String systemPrompt, String userPrompt) {
            calls++;
            if (fail) {
                throw new IllegalArgumentException("KKU AI request failed: timeout");
            }
            return response;
        }
    }
}
