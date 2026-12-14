package com.app.expiry_system.notification.service;

import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.auth.repository.AppUserRepository;
import com.app.expiry_system.ingredient.entity.Ingredient;
import com.app.expiry_system.ingredient.entity.IngredientStatus;
import com.app.expiry_system.ingredient.repository.IngredientRepository;
import com.app.expiry_system.notification.entity.NotificationType;
import com.app.expiry_system.restaurant.entity.Restaurant;
import com.app.expiry_system.restaurant.repository.RestaurantRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Daily expiry digest: at most one "near expiry" and one "expired" notification per restaurant member per day,
 * each listing the ingredients still in stock. Running it again on the same day sends nothing new,
 * so the scheduler can run it every hour to catch up after downtime.
 */
@Service
public class ExpiryAlertService {

    public static final ZoneId ALERT_ZONE = ZoneId.of("Asia/Bangkok");

    private static final Logger log = LoggerFactory.getLogger(ExpiryAlertService.class);
    private static final int MAX_LISTED_ITEMS = 5;

    private final RestaurantRepository restaurantRepository;
    private final IngredientRepository ingredientRepository;
    private final AppUserRepository appUserRepository;
    private final NotificationService notificationService;

    public ExpiryAlertService(RestaurantRepository restaurantRepository,
                              IngredientRepository ingredientRepository,
                              AppUserRepository appUserRepository,
                              NotificationService notificationService) {
        this.restaurantRepository = restaurantRepository;
        this.ingredientRepository = ingredientRepository;
        this.appUserRepository = appUserRepository;
        this.notificationService = notificationService;
    }

    /** Returns how many notifications were created. */
    public int sendDailyAlerts(LocalDate today) {
        int created = 0;
        for (Restaurant restaurant : restaurantRepository.findAll()) {
            try {
                created += sendForRestaurant(restaurant.getId(), today);
            } catch (Exception exception) {
                // one broken restaurant must not stop the others
                log.warn("Expiry alerts failed for restaurant {}: {}", restaurant.getId(), exception.getMessage());
            }
        }
        return created;
    }

    public int sendForRestaurant(String restaurantId, LocalDate today) {
        List<Ingredient> inStock = ingredientRepository.findByRestaurantId(restaurantId).stream()
                .filter(ingredient -> ingredient.getStatus() == IngredientStatus.ACTIVE
                        || ingredient.getStatus() == IngredientStatus.EXPIRED)
                .filter(ingredient -> ingredient.getQuantity() != null
                        && ingredient.getQuantity().compareTo(BigDecimal.ZERO) > 0)
                .sorted(Comparator.comparing(Ingredient::getExpiryDate)
                        .thenComparing(Ingredient::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<Ingredient> expiring = inStock.stream()
                .filter(ingredient -> {
                    long daysLeft = daysLeft(ingredient, today);
                    return daysLeft >= 0 && daysLeft <= ingredient.getNotifyDaysBefore();
                })
                .toList();
        List<Ingredient> expired = inStock.stream()
                .filter(ingredient -> daysLeft(ingredient, today) < 0)
                .toList();

        if (expiring.isEmpty() && expired.isEmpty()) {
            return 0;
        }

        List<AppUser> members = appUserRepository.findByRestaurantId(restaurantId);
        int created = 0;
        for (AppUser member : members) {
            if (!expiring.isEmpty()) {
                created += notificationService.createOnce(
                        restaurantId,
                        member.getId(),
                        NotificationType.INGREDIENT_EXPIRING,
                        "วัตถุดิบใกล้หมดอายุ " + expiring.size() + " รายการ",
                        listItems(expiring, ingredient -> describeExpiring(ingredient, today))
                                + " — ควรรีบนำไปใช้ก่อนหมดอายุ",
                        dedupKey(NotificationType.INGREDIENT_EXPIRING, today)
                ).isPresent() ? 1 : 0;
            }
            if (!expired.isEmpty()) {
                created += notificationService.createOnce(
                        restaurantId,
                        member.getId(),
                        NotificationType.INGREDIENT_EXPIRED,
                        "วัตถุดิบหมดอายุแล้ว " + expired.size() + " รายการ",
                        listItems(expired, ingredient -> describeExpired(ingredient, today))
                                + " — ควรตรวจสอบและนำออกจากคลัง",
                        dedupKey(NotificationType.INGREDIENT_EXPIRED, today)
                ).isPresent() ? 1 : 0;
            }
        }
        return created;
    }

    static String dedupKey(NotificationType type, LocalDate day) {
        return "EXPIRY_DIGEST:" + type.name() + ":" + day;
    }

    private String listItems(List<Ingredient> ingredients, Function<Ingredient, String> describe) {
        String listed = ingredients.stream()
                .limit(MAX_LISTED_ITEMS)
                .map(describe)
                .collect(Collectors.joining(", "));
        int remaining = ingredients.size() - MAX_LISTED_ITEMS;
        return remaining > 0 ? listed + " และอีก " + remaining + " รายการ" : listed;
    }

    private String describeExpiring(Ingredient ingredient, LocalDate today) {
        long daysLeft = daysLeft(ingredient, today);
        String when = daysLeft == 0 ? "หมดอายุวันนี้" : "อีก " + daysLeft + " วัน";
        return ingredient.getName() + " (" + when + ")";
    }

    private String describeExpired(Ingredient ingredient, LocalDate today) {
        return ingredient.getName() + " (เกินมา " + -daysLeft(ingredient, today) + " วัน)";
    }

    private long daysLeft(Ingredient ingredient, LocalDate today) {
        return ChronoUnit.DAYS.between(today, ingredient.getExpiryDate());
    }
}
