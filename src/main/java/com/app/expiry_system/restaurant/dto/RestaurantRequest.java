package com.app.expiry_system.restaurant.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class RestaurantRequest {

    @Schema(example = "ครัวคุณแม่")
    @NotBlank(message = "Restaurant name is required")
    @Size(max = 100, message = "Restaurant name must be under 100 characters")
    private String name;

    @Schema(example = "ร้านอาหารตามสั่ง",
            description = "ประเภทร้าน ใช้ให้ AI แนะนำเมนูให้ตรงกับร้าน เช่น ร้านอาหารตามสั่ง, คาเฟ่, ชาบู/หมูกระทะ")
    @Size(max = 100, message = "Restaurant type must be under 100 characters")
    private String restaurantType;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getRestaurantType() {
        return restaurantType;
    }

    public void setRestaurantType(String restaurantType) {
        this.restaurantType = restaurantType;
    }
}
