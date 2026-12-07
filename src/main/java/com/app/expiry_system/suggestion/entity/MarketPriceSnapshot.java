package com.app.expiry_system.suggestion.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Last price successfully fetched for a product, used when the ministry price API is down.
 */
@Entity
@Table(name = "market_price_snapshot")
public class MarketPriceSnapshot {

    @Id
    @Column(nullable = false, updatable = false, length = 20)
    private String productId;

    @Column(length = 255)
    private String productName;

    @Column(length = 30)
    private String unit;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal priceMin;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal priceMax;

    @Column(nullable = false)
    private LocalDate priceDate;

    @Column(nullable = false)
    private Instant fetchedAt;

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

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public BigDecimal getPriceMin() {
        return priceMin;
    }

    public void setPriceMin(BigDecimal priceMin) {
        this.priceMin = priceMin;
    }

    public BigDecimal getPriceMax() {
        return priceMax;
    }

    public void setPriceMax(BigDecimal priceMax) {
        this.priceMax = priceMax;
    }

    public LocalDate getPriceDate() {
        return priceDate;
    }

    public void setPriceDate(LocalDate priceDate) {
        this.priceDate = priceDate;
    }

    public Instant getFetchedAt() {
        return fetchedAt;
    }

    public void setFetchedAt(Instant fetchedAt) {
        this.fetchedAt = fetchedAt;
    }
}
