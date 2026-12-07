package com.app.expiry_system.suggestion.service;

import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.suggestion.dto.MenuCostItemResponse;
import com.app.expiry_system.suggestion.dto.MenuCostRequest;
import com.app.expiry_system.suggestion.dto.MenuCostResponse;
import com.app.expiry_system.suggestion.entity.IngredientPriceMapping;
import com.app.expiry_system.suggestion.entity.MarketPriceSnapshot;
import com.app.expiry_system.suggestion.entity.MatchSource;
import com.app.expiry_system.suggestion.repository.IngredientPriceMappingRepository;
import com.app.expiry_system.suggestion.repository.MarketPriceSnapshotRepository;
import com.app.expiry_system.suggestion.service.MarketPriceClient.MarketPrice;
import com.app.expiry_system.suggestion.service.MarketProductCatalog.CatalogProduct;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Estimates how much a restaurant must spend on the missing ingredients of a suggested menu,
 * using daily retail prices from the Ministry of Commerce.
 */
@Service
public class MenuCostService {

    private static final Logger log = LoggerFactory.getLogger(MenuCostService.class);

    static final String SOURCE = "กรมการค้าภายใน กระทรวงพาณิชย์ (ราคาขายปลีก)";
    private static final String PRICE_UNIT_PREFIX = "บาท/";
    // The ministry API returns sporadic 500s even for single calls
    private static final int REFRESH_ATTEMPTS = 2;

    // Minimum purchase quantity per price unit; anything not listed is 1 unit (1 กก., 1 ขวด, 1 ขีด).
    private static final Map<String, BigDecimal> MIN_PURCHASE_QUANTITY = Map.of("ฟอง", BigDecimal.TEN);

    private final SuggestionService suggestionService;
    private final IngredientPriceMappingRepository mappingRepository;
    private final MarketPriceSnapshotRepository snapshotRepository;
    private final MarketProductCatalog productCatalog;
    private final MarketPriceClient marketPriceClient;
    private final KkuAiClient kkuAiClient;
    private final boolean retryInBackground;
    private final ObjectMapper objectMapper = new ObjectMapper();
    // One call at a time: the ministry API fails under concurrent calls
    private final ExecutorService retryExecutor =
            Executors.newSingleThreadExecutor(Thread.ofVirtual().name("market-price-retry").factory());
    private final Set<String> pendingRetries = ConcurrentHashMap.newKeySet();

    public MenuCostService(SuggestionService suggestionService,
                           IngredientPriceMappingRepository mappingRepository,
                           MarketPriceSnapshotRepository snapshotRepository,
                           MarketProductCatalog productCatalog,
                           MarketPriceClient marketPriceClient,
                           KkuAiClient kkuAiClient,
                           @Value("${app.market-price.retry-in-background:true}") boolean retryInBackground) {
        this.suggestionService = suggestionService;
        this.mappingRepository = mappingRepository;
        this.snapshotRepository = snapshotRepository;
        this.productCatalog = productCatalog;
        this.marketPriceClient = marketPriceClient;
        this.kkuAiClient = kkuAiClient;
        this.retryInBackground = retryInBackground;
    }

    public MenuCostResponse estimateCost(MenuCostRequest request, AppUser currentUser) {
        suggestionService.validateRestaurantAccess(request.getRestaurantId(), currentUser);

        // key (normalized) -> name as the user sent it
        Map<String, String> names = new LinkedHashMap<>();
        for (String name : request.getMissingIngredients()) {
            if (name != null && !name.isBlank()) {
                names.putIfAbsent(normalizeKey(name), name.trim());
            }
        }

        Map<String, ProductMatch> matches = resolveProducts(names.keySet());

        PriceLookup priceLookup = new PriceLookup();
        List<MenuCostItemResponse> items = new ArrayList<>();
        for (Map.Entry<String, String> entry : names.entrySet()) {
            items.add(priceItem(entry.getValue(), matches.get(entry.getKey()), priceLookup));
        }
        priceLookup.failedProductIds.forEach(this::retryLater);

        List<MenuCostItemResponse> priced = items.stream().filter(MenuCostItemResponse::isPriced).toList();
        List<String> unpriced = items.stream()
                .filter(item -> !item.isPriced())
                .map(MenuCostItemResponse::getIngredientName)
                .toList();

        // Items without a price are only listed by name in unpricedIngredients
        return new MenuCostResponse(
                request.getRestaurantId(),
                request.getMenuName(),
                priced,
                sum(priced, MenuCostItemResponse::getPriceMin),
                sum(priced, MenuCostItemResponse::getPriceMax),
                sum(priced, MenuCostItemResponse::getEstimatedCost),
                priced.size(),
                unpriced,
                SOURCE
        );
    }

    /**
     * Returns key -> match. A match with a null product means the ministry does not track the item.
     * Keys missing from the result could not be matched this time (AI unavailable).
     */
    private Map<String, ProductMatch> resolveProducts(Iterable<String> keys) {
        List<String> keyList = new ArrayList<>();
        keys.forEach(keyList::add);

        Map<String, ProductMatch> matches = new HashMap<>();
        List<String> unknownKeys = new ArrayList<>(keyList);
        for (IngredientPriceMapping mapping : mappingRepository.findByIngredientNameIn(keyList)) {
            CatalogProduct product = mapping.getProductId() == null
                    ? null
                    : new CatalogProduct(mapping.getProductId(), mapping.getProductName());
            matches.put(mapping.getIngredientName(), new ProductMatch(product));
            unknownKeys.remove(mapping.getIngredientName());
        }

        if (!unknownKeys.isEmpty()) {
            matches.putAll(learnMappings(unknownKeys));
        }
        return matches;
    }

    private Map<String, ProductMatch> learnMappings(List<String> keys) {
        List<CatalogProduct> catalog = productCatalog.getRetailProducts();

        Map<String, ProductMatch> learned = new HashMap<>();
        List<String> needAi = new ArrayList<>();
        for (String key : keys) {
            Optional<CatalogProduct> match = catalog.stream()
                    .filter(product -> normalizeKey(product.productName()).contains(key))
                    .findFirst();
            if (match.isPresent()) {
                saveMapping(key, match.get(), MatchSource.SUBSTRING);
                learned.put(key, new ProductMatch(match.get()));
            } else {
                needAi.add(key);
            }
        }

        if (!needAi.isEmpty()) {
            matchWithAi(needAi, catalog).forEach((key, productId) -> {
                if (productId == null) {
                    saveMapping(key, null, MatchSource.AI);
                    learned.put(key, new ProductMatch(null));
                    return;
                }
                Optional<CatalogProduct> product = productCatalog.findById(productId);
                if (product.isEmpty()) {
                    // AI invented an id: do not remember it, try again next time
                    log.warn("AI returned unknown productId {} for {}", productId, key);
                    return;
                }
                saveMapping(key, product.get(), MatchSource.AI);
                learned.put(key, new ProductMatch(product.get()));
            });
        }
        return learned;
    }

    /**
     * Returns key -> productId (null = AI says no matching product). Names missing from the result were not answered.
     */
    private Map<String, String> matchWithAi(List<String> keys, List<CatalogProduct> catalog) {
        String systemPrompt = """
                You match restaurant ingredient names to products in a Thai market price catalog.
                Return only valid JSON. Do not include markdown, comments, or extra text.
                The JSON schema must be:
                {
                  "matches": [
                    { "ingredientName": "string", "productId": "string or null" }
                  ]
                }
                """;

        String userPrompt = """
                Ingredients:
                %s
                Catalog (productId|productName):
                %s
                Rules:
                - Return one match for every ingredient, using the ingredient name exactly as given.
                - Choose the single product that is the same food item a restaurant would buy for this ingredient.
                - productId must be copied from the catalog. Never invent an id.
                - When several grades exist, prefer the standard or mixed grade (คละ).
                - If no catalog product is the same item (for example sauces, seasonings, or herbs not listed), use null.
                """.formatted(
                keys.stream().map(key -> "- " + key).collect(Collectors.joining("\n")),
                catalog.stream().map(product -> product.productId() + "|" + product.productName())
                        .collect(Collectors.joining("\n")));

        try {
            JsonNode matches = objectMapper.readTree(kkuAiClient.completeJson(systemPrompt, userPrompt)).path("matches");
            Map<String, String> result = new HashMap<>();
            for (JsonNode match : matches) {
                String key = normalizeKey(match.path("ingredientName").asText(""));
                if (!keys.contains(key)) {
                    continue;
                }
                JsonNode productIdNode = match.path("productId");
                String productId = productIdNode.isTextual() && !productIdNode.asText().isBlank()
                        && !productIdNode.asText().equalsIgnoreCase("null")
                        ? productIdNode.asText().trim()
                        : null;
                result.put(key, productId);
            }
            return result;
        } catch (Exception exception) {
            log.warn("AI ingredient matching failed: {}", exception.getMessage());
            return Map.of();
        }
    }

    private void saveMapping(String key, CatalogProduct product, MatchSource matchSource) {
        IngredientPriceMapping mapping = new IngredientPriceMapping();
        mapping.setIngredientName(key);
        mapping.setProductId(product == null ? null : product.productId());
        mapping.setProductName(product == null ? null : product.productName());
        mapping.setMatchSource(matchSource);
        try {
            mappingRepository.save(mapping);
        } catch (DataIntegrityViolationException exception) {
            // Another request saved the same name first; the existing mapping is fine.
        }
    }

    private MenuCostItemResponse priceItem(String ingredientName, ProductMatch match, PriceLookup priceLookup) {
        if (match == null) {
            return MenuCostItemResponse.unpriced(ingredientName, MenuCostItemResponse.STATUS_MATCH_FAILED, null, null);
        }
        if (match.product() == null) {
            return MenuCostItemResponse.unpriced(ingredientName, MenuCostItemResponse.STATUS_NOT_IN_CATALOG, null, null);
        }

        CatalogProduct product = match.product();
        Optional<MarketPriceSnapshot> snapshot = snapshotRepository.findById(product.productId());
        if (snapshot.isPresent() && isFetchedToday(snapshot.get())) {
            // Already fetched today (usually by MarketPriceRefreshScheduler): no need to wait on the slow API
            return toPricedItem(ingredientName, toMarketPrice(snapshot.get()), MenuCostItemResponse.SOURCE_LIVE);
        }

        Optional<MarketPrice> livePrice = priceLookup.fetchLive(product.productId());
        if (livePrice.isPresent()) {
            saveSnapshot(livePrice.get());
            return toPricedItem(ingredientName, livePrice.get(), MenuCostItemResponse.SOURCE_LIVE);
        }

        if (snapshot.isPresent()) {
            return toPricedItem(ingredientName, toMarketPrice(snapshot.get()), MenuCostItemResponse.SOURCE_LAST_KNOWN);
        }

        return MenuCostItemResponse.unpriced(ingredientName, MenuCostItemResponse.STATUS_PRICE_UNAVAILABLE,
                product.productId(), product.productName());
    }

    private MenuCostItemResponse toPricedItem(String ingredientName, MarketPrice marketPrice, String priceSource) {
        String unit = toPurchaseUnit(marketPrice.unit());
        BigDecimal quantity = MIN_PURCHASE_QUANTITY.getOrDefault(unit, BigDecimal.ONE);
        BigDecimal priceMin = money(marketPrice.priceMin().multiply(quantity));
        BigDecimal priceMax = money(marketPrice.priceMax().multiply(quantity));
        BigDecimal estimatedCost = money(priceMin.add(priceMax).divide(BigDecimal.TWO, 4, RoundingMode.HALF_UP));

        return MenuCostItemResponse.priced(ingredientName, marketPrice.productId(), marketPrice.productName(),
                quantity, unit, priceMin, priceMax, estimatedCost, marketPrice.priceDate(), priceSource);
    }

    /**
     * Fetches the price of every product that some ingredient is mapped to, one call at a time, and stores it.
     * Returns how many products got a price.
     */
    public int refreshStoredPrices() {
        int refreshed = 0;
        for (String productId : mappingRepository.findMappedProductIds()) {
            Optional<MarketPrice> price = fetchWithRetry(productId);
            if (price.isPresent()) {
                saveSnapshot(price.get());
                refreshed++;
            }
        }
        return refreshed;
    }

    /**
     * Fetches a price the request could not get, so the next request for it has one.
     */
    private void retryLater(String productId) {
        if (!retryInBackground || !pendingRetries.add(productId)) {
            return;
        }
        retryExecutor.execute(() -> {
            try {
                fetchWithRetry(productId).ifPresent(this::saveSnapshot);
            } finally {
                pendingRetries.remove(productId);
            }
        });
    }

    private Optional<MarketPrice> fetchWithRetry(String productId) {
        for (int attempt = 1; attempt <= REFRESH_ATTEMPTS; attempt++) {
            try {
                return marketPriceClient.getLatestPrice(productId);
            } catch (Exception exception) {
                log.warn("Market price refresh failed for {} (attempt {}/{}): {}",
                        productId, attempt, REFRESH_ATTEMPTS, exception.getMessage());
            }
        }
        return Optional.empty();
    }

    private boolean isFetchedToday(MarketPriceSnapshot snapshot) {
        return snapshot.getFetchedAt() != null
                && LocalDate.ofInstant(snapshot.getFetchedAt(), MarketPriceClient.BANGKOK)
                .equals(LocalDate.now(MarketPriceClient.BANGKOK));
    }

    private MarketPrice toMarketPrice(MarketPriceSnapshot snapshot) {
        return new MarketPrice(snapshot.getProductId(), snapshot.getProductName(), snapshot.getUnit(),
                snapshot.getPriceMin(), snapshot.getPriceMax(), snapshot.getPriceDate());
    }

    private void saveSnapshot(MarketPrice price) {
        MarketPriceSnapshot snapshot = snapshotRepository.findById(price.productId()).orElseGet(MarketPriceSnapshot::new);
        if (snapshot.getPriceDate() != null && snapshot.getPriceDate().isAfter(price.priceDate())) {
            return;
        }
        snapshot.setProductId(price.productId());
        snapshot.setProductName(price.productName());
        snapshot.setUnit(price.unit());
        snapshot.setPriceMin(price.priceMin());
        snapshot.setPriceMax(price.priceMax());
        snapshot.setPriceDate(price.priceDate());
        snapshot.setFetchedAt(Instant.now());
        try {
            snapshotRepository.save(snapshot);
        } catch (DataIntegrityViolationException exception) {
            // Another request stored the same product at the same time; either copy is fine.
        }
    }

    private String toPurchaseUnit(String priceUnit) {
        String unit = priceUnit == null ? "" : priceUnit.trim();
        return unit.startsWith(PRICE_UNIT_PREFIX) ? unit.substring(PRICE_UNIT_PREFIX.length()).trim() : unit;
    }

    private BigDecimal sum(List<MenuCostItemResponse> items, Function<MenuCostItemResponse, BigDecimal> field) {
        return money(items.stream().map(field).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private String normalizeKey(String name) {
        return name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private record ProductMatch(CatalogProduct product) {
    }

    /**
     * Per-request live price lookup. After the first failure the API is treated as down for the rest of
     * the request, so a hanging API costs one timeout instead of one per ingredient.
     */
    private class PriceLookup {

        private boolean apiDown;
        private final List<String> failedProductIds = new ArrayList<>();

        Optional<MarketPrice> fetchLive(String productId) {
            if (apiDown) {
                failedProductIds.add(productId);
                return Optional.empty();
            }
            try {
                return marketPriceClient.getLatestPrice(productId);
            } catch (Exception exception) {
                log.warn("Market price API unavailable ({}), using stored prices: {}", productId, exception.getMessage());
                apiDown = true;
                failedProductIds.add(productId);
                return Optional.empty();
            }
        }
    }
}
