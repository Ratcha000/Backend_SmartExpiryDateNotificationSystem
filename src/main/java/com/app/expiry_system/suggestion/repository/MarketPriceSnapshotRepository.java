package com.app.expiry_system.suggestion.repository;

import com.app.expiry_system.suggestion.entity.MarketPriceSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketPriceSnapshotRepository extends JpaRepository<MarketPriceSnapshot, String> {
}
