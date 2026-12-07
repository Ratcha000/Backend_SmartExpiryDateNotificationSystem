package com.app.expiry_system.suggestion.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Ministry of Commerce product list (product_id -> name), bundled as a file so matching ingredient names
 * never depends on the ministry API being up. Source: doc/ข้อมูลสินค้าเกษตร.xlsx exported to
 * src/main/resources/market/moc-products.tsv — re-export that file when the ministry adds products.
 */
@Component
public class MarketProductCatalog {

    static final String RESOURCE_PATH = "market/moc-products.tsv";

    private static final String RETAIL_SELL_TYPE = "ขายปลีก";
    private static final String ORGANIC_KEYWORD = "อินทรีย์";

    private final List<CatalogProduct> retailProducts;
    private final Map<String, CatalogProduct> retailProductsById;

    public MarketProductCatalog() {
        this.retailProducts = Collections.unmodifiableList(loadRetailProducts());
        this.retailProductsById = retailProducts.stream()
                .collect(Collectors.toMap(CatalogProduct::productId, Function.identity(), (first, second) -> first));
    }

    /**
     * Retail, non-organic products only.
     */
    public List<CatalogProduct> getRetailProducts() {
        return retailProducts;
    }

    public Optional<CatalogProduct> findById(String productId) {
        return Optional.ofNullable(retailProductsById.get(productId));
    }

    private List<CatalogProduct> loadRetailProducts() {
        ClassPathResource resource = new ClassPathResource(RESOURCE_PATH);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            List<CatalogProduct> products = new ArrayList<>();
            reader.readLine(); // header
            String line;
            while ((line = reader.readLine()) != null) {
                String[] columns = line.split("\t", -1);
                if (columns.length < 4) {
                    continue;
                }
                String productId = columns[0].trim();
                String productName = columns[1].trim();
                if (productId.isBlank() || productName.isBlank()) {
                    continue;
                }
                if (!RETAIL_SELL_TYPE.equals(columns[3].trim()) || productName.contains(ORGANIC_KEYWORD)) {
                    continue;
                }
                products.add(new CatalogProduct(productId, productName));
            }
            return products;
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read market product catalog " + RESOURCE_PATH, exception);
        }
    }

    public record CatalogProduct(String productId, String productName) {
    }
}
