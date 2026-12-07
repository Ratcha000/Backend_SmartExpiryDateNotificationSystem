package com.app.expiry_system.suggestion.dto;

import java.util.List;

public class NearExpiryIngredientSuggestionResponse {

    private String restaurantId;
    private List<NearExpiryIngredientResponse> nearExpiryIngredients;
    private List<SuggestedMenuResponse> menus;

    public NearExpiryIngredientSuggestionResponse(String restaurantId,
                                                  List<NearExpiryIngredientResponse> nearExpiryIngredients,
                                                  List<SuggestedMenuResponse> menus) {
        this.restaurantId = restaurantId;
        this.nearExpiryIngredients = nearExpiryIngredients;
        this.menus = menus;
    }

    public String getRestaurantId() {
        return restaurantId;
    }

    public List<NearExpiryIngredientResponse> getNearExpiryIngredients() {
        return nearExpiryIngredients;
    }

    public List<SuggestedMenuResponse> getMenus() {
        return menus;
    }
}
