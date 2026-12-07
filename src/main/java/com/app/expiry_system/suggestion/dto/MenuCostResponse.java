package com.app.expiry_system.suggestion.dto;

import java.math.BigDecimal;
import java.util.List;

public class MenuCostResponse {

    private String restaurantId;
    private String menuName;
    private List<MenuCostItemResponse> items;
    private BigDecimal totalMin;
    private BigDecimal totalMax;
    private BigDecimal totalEstimated;
    private int pricedCount;
    private List<String> unpricedIngredients;
    private String source;

    public MenuCostResponse(String restaurantId, String menuName, List<MenuCostItemResponse> items,
                            BigDecimal totalMin, BigDecimal totalMax, BigDecimal totalEstimated,
                            int pricedCount, List<String> unpricedIngredients, String source) {
        this.restaurantId = restaurantId;
        this.menuName = menuName;
        this.items = items;
        this.totalMin = totalMin;
        this.totalMax = totalMax;
        this.totalEstimated = totalEstimated;
        this.pricedCount = pricedCount;
        this.unpricedIngredients = unpricedIngredients;
        this.source = source;
    }

    public String getRestaurantId() {
        return restaurantId;
    }

    public String getMenuName() {
        return menuName;
    }

    public List<MenuCostItemResponse> getItems() {
        return items;
    }

    public BigDecimal getTotalMin() {
        return totalMin;
    }

    public BigDecimal getTotalMax() {
        return totalMax;
    }

    public BigDecimal getTotalEstimated() {
        return totalEstimated;
    }

    public int getPricedCount() {
        return pricedCount;
    }

    public List<String> getUnpricedIngredients() {
        return unpricedIngredients;
    }

    public String getSource() {
        return source;
    }
}
