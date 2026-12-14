package com.app.expiry_system.notification.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.auth.entity.UserRole;
import com.app.expiry_system.auth.repository.AppUserRepository;
import com.app.expiry_system.ingredient.entity.Ingredient;
import com.app.expiry_system.ingredient.entity.IngredientStatus;
import com.app.expiry_system.ingredient.repository.IngredientRepository;
import com.app.expiry_system.notification.entity.AppNotification;
import com.app.expiry_system.notification.entity.NotificationType;
import com.app.expiry_system.notification.repository.AppNotificationRepository;
import com.app.expiry_system.restaurant.entity.Restaurant;
import com.app.expiry_system.restaurant.repository.RestaurantRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {"app.push.enabled=false", "app.expiry-alert.enabled=false"})
@ActiveProfiles("dev")
@Transactional
class ExpiryAlertServiceIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);

    @Autowired private ExpiryAlertService expiryAlertService;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private RestaurantRepository restaurantRepository;
    @Autowired private IngredientRepository ingredientRepository;
    @Autowired private AppNotificationRepository notificationRepository;

    private Restaurant restaurant;
    private AppUser manager;
    private AppUser employee;

    @BeforeEach
    void setUp() {
        restaurant = restaurant("Alert Kitchen");
        manager = user("alert-manager", UserRole.MANAGER, restaurant.getId());
        employee = user("alert-employee", UserRole.EMPLOYEE, restaurant.getId());
    }

    @Test
    void sendsOneExpiringAndOneExpiredDigestToEveryMember() {
        ingredient(restaurant.getId(), "Milk", TODAY.plusDays(1), 2, "1", IngredientStatus.ACTIVE);
        ingredient(restaurant.getId(), "Chicken", TODAY, 1, "2", IngredientStatus.ACTIVE);
        ingredient(restaurant.getId(), "Old cream", TODAY.minusDays(2), 2, "1", IngredientStatus.EXPIRED);
        // not alerted: outside the notify window, used up, deleted
        ingredient(restaurant.getId(), "Rice", TODAY.plusDays(10), 3, "5", IngredientStatus.ACTIVE);
        ingredient(restaurant.getId(), "Used eggs", TODAY, 2, "0", IngredientStatus.USED);
        ingredient(restaurant.getId(), "Deleted fish", TODAY, 2, "3", IngredientStatus.DELETED);

        int created = expiryAlertService.sendForRestaurant(restaurant.getId(), TODAY);

        assertEquals(4, created);
        for (AppUser member : List.of(manager, employee)) {
            List<AppNotification> notifications = notificationRepository.findByUserId(member.getId());
            assertEquals(2, notifications.size());

            AppNotification expiring = byType(notifications, NotificationType.INGREDIENT_EXPIRING);
            assertEquals("วัตถุดิบใกล้หมดอายุ 2 รายการ", expiring.getTitle());
            assertTrue(expiring.getMessage().startsWith("Chicken (หมดอายุวันนี้), Milk (อีก 1 วัน)"),
                    expiring.getMessage());
            assertFalse(expiring.getMessage().contains("Rice"));
            assertFalse(expiring.getMessage().contains("Used eggs"));
            assertFalse(expiring.getMessage().contains("Deleted fish"));
            assertFalse(expiring.isRead());

            AppNotification expired = byType(notifications, NotificationType.INGREDIENT_EXPIRED);
            assertEquals("วัตถุดิบหมดอายุแล้ว 1 รายการ", expired.getTitle());
            assertTrue(expired.getMessage().startsWith("Old cream (เกินมา 2 วัน)"), expired.getMessage());
        }
    }

    @Test
    void runningAgainTheSameDaySendsNothingButTheNextDaySendsAgain() {
        ingredient(restaurant.getId(), "Milk", TODAY.plusDays(2), 3, "1", IngredientStatus.ACTIVE);

        assertEquals(2, expiryAlertService.sendForRestaurant(restaurant.getId(), TODAY));
        assertEquals(0, expiryAlertService.sendForRestaurant(restaurant.getId(), TODAY));
        assertEquals(1, notificationRepository.findByUserId(manager.getId()).size());

        assertEquals(2, expiryAlertService.sendForRestaurant(restaurant.getId(), TODAY.plusDays(1)));
        assertEquals(2, notificationRepository.findByUserId(manager.getId()).size());
    }

    @Test
    void sendsNothingWhenNothingIsNearExpiry() {
        ingredient(restaurant.getId(), "Rice", TODAY.plusDays(10), 3, "5", IngredientStatus.ACTIVE);

        assertEquals(0, expiryAlertService.sendForRestaurant(restaurant.getId(), TODAY));
        assertTrue(notificationRepository.findByUserId(manager.getId()).isEmpty());
    }

    @Test
    void onlyMembersOfTheRestaurantAreNotified() {
        Restaurant other = restaurant("Other Kitchen");
        AppUser outsider = user("alert-outsider", UserRole.MANAGER, other.getId());
        ingredient(restaurant.getId(), "Milk", TODAY, 1, "1", IngredientStatus.ACTIVE);

        expiryAlertService.sendDailyAlerts(TODAY);

        assertEquals(1, notificationRepository.findByUserId(manager.getId()).size());
        assertTrue(notificationRepository.findByUserId(outsider.getId()).isEmpty());
    }

    @Test
    void longListsAreShortenedInTheMessage() {
        for (int i = 1; i <= 7; i++) {
            ingredient(restaurant.getId(), "Item " + i, TODAY.plusDays(1), 2, "1", IngredientStatus.ACTIVE);
        }

        expiryAlertService.sendForRestaurant(restaurant.getId(), TODAY);

        AppNotification expiring = byType(notificationRepository.findByUserId(manager.getId()),
                NotificationType.INGREDIENT_EXPIRING);
        assertEquals("วัตถุดิบใกล้หมดอายุ 7 รายการ", expiring.getTitle());
        assertTrue(expiring.getMessage().contains("Item 5 (อีก 1 วัน) และอีก 2 รายการ"), expiring.getMessage());
        assertFalse(expiring.getMessage().contains("Item 6"));
    }

    private AppNotification byType(List<AppNotification> notifications, NotificationType type) {
        return notifications.stream().filter(n -> n.getType() == type).findFirst().orElseThrow();
    }

    private Restaurant restaurant(String name) {
        Restaurant r = new Restaurant();
        r.setName(name);
        r.setManagerId("manager-seed");
        r.setInviteCode(UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        return restaurantRepository.save(r);
    }

    private AppUser user(String name, UserRole role, String restaurantId) {
        AppUser u = new AppUser();
        u.setEmail(name + "@test.com");
        u.setPasswordHash("hash");
        u.setDisplayName(name);
        u.setRole(role);
        u.setRestaurantId(restaurantId);
        return appUserRepository.save(u);
    }

    private void ingredient(String restaurantId, String name, LocalDate expiryDate, int notifyDaysBefore,
                            String quantity, IngredientStatus status) {
        Ingredient ingredient = new Ingredient();
        ingredient.setRestaurantId(restaurantId);
        ingredient.setName(name);
        ingredient.setCategory("test");
        ingredient.setInitialQuantity(new BigDecimal("5"));
        ingredient.setQuantity(new BigDecimal(quantity));
        ingredient.setUnit("kg");
        ingredient.setExpiryDate(expiryDate);
        ingredient.setNotifyDaysBefore(notifyDaysBefore);
        ingredient.setStatus(status);
        ingredientRepository.save(ingredient);
    }
}
