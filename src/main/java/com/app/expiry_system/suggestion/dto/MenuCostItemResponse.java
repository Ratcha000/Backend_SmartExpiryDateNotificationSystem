package com.app.expiry_system.suggestion.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.math.BigDecimal;
import java.time.LocalDate;

public class MenuCostItemResponse {

    /** Has a price; see priceSource for whether it is today's or the last known one. */
    public static final String STATUS_PRICED = "PRICED";
    /** The ministry does not track this item (e.g. fish sauce). Retrying will not help. */
    public static final String STATUS_NOT_IN_CATALOG = "NOT_IN_CATALOG";
    /** Could not decide which product this is (AI unavailable). Retry later. */
    public static final String STATUS_MATCH_FAILED = "MATCH_FAILED";
    /** Product is known but the price API is down and no earlier price is stored. Retry later. */
    public static final String STATUS_PRICE_UNAVAILABLE = "PRICE_UNAVAILABLE";

    /** Fetched from the ministry API during this request (or earlier today). */
    public static final String SOURCE_LIVE = "LIVE";
    /** Price API unavailable; using the last price stored in our database. */
    public static final String SOURCE_LAST_KNOWN = "LAST_KNOWN";

    private String ingredientName;
    private String status;
    private String productId;
    private String productName;
    private BigDecimal quantity;
    private String unit;
    private BigDecimal priceMin;
    private BigDecimal priceMax;
    private BigDecimal estimatedCost;
    private LocalDate priceDate;
    private String priceSource;

    public static MenuCostItemResponse unpriced(String ingredientName, String status,
                                                String productId, String productName) {
        MenuCostItemResponse item = new MenuCostItemResponse();
        item.ingredientName = ingredientName;
        item.status = status;
        item.productId = productId;
        item.productName = productName;
        return item;
    }

    public static MenuCostItemResponse priced(String ingredientName, String productId, String productName,
                                              BigDecimal quantity, String unit, BigDecimal priceMin,
                                              BigDecimal priceMax, BigDecimal estimatedCost, LocalDate priceDate,
                                              String priceSource) {
        MenuCostItemResponse item = new MenuCostItemResponse();
        item.ingredientName = ingredientName;
        item.status = STATUS_PRICED;
        item.productId = productId;
        item.productName = productName;
        item.quantity = quantity;
        item.unit = unit;
        item.priceMin = priceMin;
        item.priceMax = priceMax;
        item.estimatedCost = estimatedCost;
        item.priceDate = priceDate;
        item.priceSource = priceSource;
        return item;
    }

    @JsonIgnore
    public boolean isPriced() {
        return STATUS_PRICED.equals(status);
    }

    public String getIngredientName() {
        return ingredientName;
    }

    public String getStatus() {
        return status;
    }

    public String getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public String getUnit() {
        return unit;
    }

    public BigDecimal getPriceMin() {
        return priceMin;
    }

    public BigDecimal getPriceMax() {
        return priceMax;
    }

    public BigDecimal getEstimatedCost() {
        return estimatedCost;
    }

    public LocalDate getPriceDate() {
        return priceDate;
    }

    public String getPriceSource() {
        return priceSource;
    }
}
