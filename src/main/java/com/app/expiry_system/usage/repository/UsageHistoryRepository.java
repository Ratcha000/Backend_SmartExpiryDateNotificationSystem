package com.app.expiry_system.usage.repository;

import com.app.expiry_system.usage.entity.UsageActionType;
import com.app.expiry_system.usage.entity.UsageHistory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UsageHistoryRepository extends JpaRepository<UsageHistory, String> {

    List<UsageHistory> findByIngredientId(String ingredientId);

    List<UsageHistory> findByRestaurantId(String restaurantId);

    // Filtered + sorted in the database (GET /api/usage-history), newest first.
    List<UsageHistory> findByRestaurantIdOrderByPerformedAtDesc(String restaurantId);

    List<UsageHistory> findByRestaurantIdAndIngredientIdOrderByPerformedAtDesc(String restaurantId, String ingredientId);

    List<UsageHistory> findByRestaurantIdAndActionTypeOrderByPerformedAtDesc(String restaurantId, UsageActionType actionType);

    List<UsageHistory> findByRestaurantIdAndIngredientIdAndActionTypeOrderByPerformedAtDesc(
            String restaurantId, String ingredientId, UsageActionType actionType);
}
