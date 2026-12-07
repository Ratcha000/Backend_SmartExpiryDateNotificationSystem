package com.app.expiry_system.suggestion.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Remembers which Ministry of Commerce product an ingredient name maps to,
 * so the catalog and AI are only needed the first time a name is seen.
 * A null productId means "no matching product" (no price data).
 */
@Entity
@Table(name = "ingredient_price_mapping")
public class IngredientPriceMapping {

    @Id
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(nullable = false, unique = true, length = 120)
    private String ingredientName;

    @Column(length = 20)
    private String productId;

    @Column(length = 255)
    private String productName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MatchSource matchSource;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        if (id == null) {
            id = UUID.randomUUID().toString();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public String getId() {
        return id;
    }

    public String getIngredientName() {
        return ingredientName;
    }

    public void setIngredientName(String ingredientName) {
        this.ingredientName = ingredientName;
    }

    public String getProductId() {
        return productId;
    }

    public void setProductId(String productId) {
        this.productId = productId;
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public MatchSource getMatchSource() {
        return matchSource;
    }

    public void setMatchSource(MatchSource matchSource) {
        this.matchSource = matchSource;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
