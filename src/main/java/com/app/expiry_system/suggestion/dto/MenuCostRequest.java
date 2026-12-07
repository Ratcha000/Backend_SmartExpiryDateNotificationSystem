package com.app.expiry_system.suggestion.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public class MenuCostRequest {

    @NotBlank
    private String restaurantId;

    @Schema(example = "ผัดกะเพราไก่")
    private String menuName;

    @NotEmpty
    @Schema(example = "[\"อกไก่\", \"ไข่ไก่\", \"น้ำปลา\"]")
    private List<@NotBlank String> missingIngredients;

    public String getRestaurantId() {
        return restaurantId;
    }

    public void setRestaurantId(String restaurantId) {
        this.restaurantId = restaurantId;
    }

    public String getMenuName() {
        return menuName;
    }

    public void setMenuName(String menuName) {
        this.menuName = menuName;
    }

    public List<String> getMissingIngredients() {
        return missingIngredients;
    }

    public void setMissingIngredients(List<String> missingIngredients) {
        this.missingIngredients = missingIngredients;
    }
}
