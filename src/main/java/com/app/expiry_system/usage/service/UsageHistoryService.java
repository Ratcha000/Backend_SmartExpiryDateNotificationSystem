package com.app.expiry_system.usage.service;

import com.app.expiry_system.common.exception.ForbiddenException;
import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.auth.entity.UserRole;
import com.app.expiry_system.auth.repository.AppUserRepository;
import com.app.expiry_system.ingredient.entity.Ingredient;
import com.app.expiry_system.ingredient.repository.IngredientRepository;
import com.app.expiry_system.restaurant.repository.RestaurantRepository;
import com.app.expiry_system.usage.dto.UsageHistoryRequest;
import com.app.expiry_system.usage.dto.UsageHistoryResponse;
import com.app.expiry_system.usage.entity.UsageActionType;
import com.app.expiry_system.usage.entity.UsageHistory;
import com.app.expiry_system.usage.repository.UsageHistoryRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsageHistoryService {

    private final UsageHistoryRepository usageHistoryRepository;
    private final IngredientRepository ingredientRepository;
    private final RestaurantRepository restaurantRepository;
    private final AppUserRepository appUserRepository;

    public UsageHistoryService(UsageHistoryRepository usageHistoryRepository,
                               IngredientRepository ingredientRepository,
                               RestaurantRepository restaurantRepository,
                               AppUserRepository appUserRepository) {
        this.appUserRepository = appUserRepository;
        this.usageHistoryRepository = usageHistoryRepository;
        this.ingredientRepository = ingredientRepository;
        this.restaurantRepository = restaurantRepository;
    }

    @Transactional
    public UsageHistoryResponse createHistory(UsageHistoryRequest request, AppUser currentUser) {
        Ingredient ingredient = findAccessibleIngredient(request.getIngredientId(), currentUser);

        UsageHistory history = new UsageHistory();
        history.setIngredientId(ingredient.getId());
        history.setIngredientName(ingredient.getName());
        history.setActionType(request.getActionType());
        history.setQuantityChanged(normalizeNullable(request.getQuantityChanged()));
        history.setUnit(ingredient.getUnit());
        history.setQuantityBefore(normalizeNullable(request.getQuantityBefore()));
        history.setQuantityAfter(normalizeNullable(request.getQuantityAfter()));
        history.setPerformedBy(currentUser.getId());
        history.setRestaurantId(ingredient.getRestaurantId());
        history.setNote(blankToNull(request.getNote()));

        return toResponse(usageHistoryRepository.save(history), currentUser.getDisplayName());
    }

    public List<UsageHistoryResponse> getHistories(String restaurantId, String ingredientId, String actionType, AppUser currentUser) {
        validateManagerRestaurantAccess(restaurantId, currentUser);

        boolean byIngredient = ingredientId != null && !ingredientId.isBlank();
        boolean byAction = actionType != null && !actionType.isBlank();
        UsageActionType action = null;
        if (byAction) {
            action = parseActionType(actionType);
            if (action == null) {
                return List.of(); // unknown action type matches nothing (previous behaviour)
            }
        }

        List<UsageHistory> histories;
        if (byIngredient && byAction) {
            histories = usageHistoryRepository.findByRestaurantIdAndIngredientIdAndActionTypeOrderByPerformedAtDesc(
                    restaurantId, ingredientId.trim(), action);
        } else if (byIngredient) {
            histories = usageHistoryRepository.findByRestaurantIdAndIngredientIdOrderByPerformedAtDesc(
                    restaurantId, ingredientId.trim());
        } else if (byAction) {
            histories = usageHistoryRepository.findByRestaurantIdAndActionTypeOrderByPerformedAtDesc(restaurantId, action);
        } else {
            histories = usageHistoryRepository.findByRestaurantIdOrderByPerformedAtDesc(restaurantId);
        }
        return toResponses(histories);
    }

    public UsageHistoryResponse getHistoryById(String id, AppUser currentUser) {
        UsageHistory history = usageHistoryRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Usage history not found"));
        validateManagerRestaurantAccess(history.getRestaurantId(), currentUser);
        return toResponses(List.of(history)).get(0);
    }

    private Ingredient findAccessibleIngredient(String id, AppUser currentUser) {
        Ingredient ingredient = ingredientRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Ingredient not found"));
        validateRestaurantAccess(ingredient.getRestaurantId(), currentUser);
        return ingredient;
    }

    private void validateManagerRestaurantAccess(String restaurantId, AppUser currentUser) {
        validateRestaurantAccess(restaurantId, currentUser);
        if (currentUser.getRole() != UserRole.MANAGER) {
            throw new ForbiddenException("Only Managers can access usage history reports");
        }
    }

    private void validateRestaurantAccess(String restaurantId, AppUser currentUser) {
        if (restaurantId == null || restaurantId.isBlank()) {
            throw new IllegalArgumentException("restaurantId is required");
        }
        if (currentUser.getRestaurantId() == null || currentUser.getRestaurantId().isBlank()) {
            throw new IllegalArgumentException("User is not assigned to any restaurant");
        }
        if (!restaurantId.equals(currentUser.getRestaurantId())) {
            throw new ForbiddenException("Unauthorized to access this restaurant");
        }
        if (!restaurantRepository.existsById(restaurantId)) {
            throw new IllegalArgumentException("Restaurant not found");
        }
    }

    /**
     * Resolves performedBy (user id) to a display name with one query for the whole list.
     * Members who left the restaurant still resolve, because the user row is kept.
     */
    private List<UsageHistoryResponse> toResponses(List<UsageHistory> histories) {
        Set<String> userIds = histories.stream().map(UsageHistory::getPerformedBy).collect(Collectors.toSet());
        Map<String, String> names = appUserRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(AppUser::getId, AppUser::getDisplayName));
        return histories.stream()
                .map(history -> toResponse(history, names.get(history.getPerformedBy())))
                .collect(Collectors.toList());
    }

    private UsageActionType parseActionType(String actionType) {
        try {
            return UsageActionType.valueOf(actionType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private UsageHistoryResponse toResponse(UsageHistory history, String performedByName) {
        return new UsageHistoryResponse(
                history.getId(),
                history.getIngredientId(),
                history.getIngredientName(),
                history.getActionType(),
                history.getQuantityChanged(),
                history.getUnit(),
                history.getQuantityBefore(),
                history.getQuantityAfter(),
                history.getPerformedBy(),
                performedByName,
                history.getPerformedAt(),
                history.getRestaurantId(),
                history.getNote()
        );
    }

    private BigDecimal normalizeNullable(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros();
    }

    private String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
