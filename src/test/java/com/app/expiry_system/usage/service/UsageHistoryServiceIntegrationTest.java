package com.app.expiry_system.usage.service;

import com.app.expiry_system.common.exception.ForbiddenException;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.auth.entity.UserRole;
import com.app.expiry_system.auth.repository.AppUserRepository;
import com.app.expiry_system.ingredient.dto.IngredientRequest;
import com.app.expiry_system.ingredient.dto.QuantityChangeRequest;
import com.app.expiry_system.ingredient.service.IngredientService;
import com.app.expiry_system.restaurant.entity.Restaurant;
import com.app.expiry_system.restaurant.repository.RestaurantRepository;
import com.app.expiry_system.usage.dto.UsageHistoryRequest;
import com.app.expiry_system.usage.entity.UsageActionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("dev")
@Transactional
class UsageHistoryServiceIntegrationTest {

    @Autowired
    private UsageHistoryService usageHistoryService;

    @Autowired
    private IngredientService ingredientService;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private RestaurantRepository restaurantRepository;

    private AppUser manager;
    private AppUser employee;
    private Restaurant restaurant;
    private String ingredientId;

    @BeforeEach
    void setUp() {
        restaurant = new Restaurant();
        restaurant.setName("History Test Kitchen");
        restaurant.setManagerId("manager-seed");
        restaurant = restaurantRepository.save(restaurant);

        manager = new AppUser();
        manager.setEmail("history-manager@test.com");
        manager.setPasswordHash("hash");
        manager.setDisplayName("Manager");
        manager.setRole(UserRole.MANAGER);
        manager.setRestaurantId(restaurant.getId());
        manager = appUserRepository.save(manager);

        employee = new AppUser();
        employee.setEmail("history-employee@test.com");
        employee.setPasswordHash("hash");
        employee.setDisplayName("Employee");
        employee.setRole(UserRole.EMPLOYEE);
        employee.setRestaurantId(restaurant.getId());
        employee = appUserRepository.save(employee);

        restaurant.setManagerId(manager.getId());
        restaurantRepository.save(restaurant);

        IngredientRequest ingredientRequest = new IngredientRequest();
        ingredientRequest.setRestaurantId(restaurant.getId());
        ingredientRequest.setName("Palm sugar");
        ingredientRequest.setCategory("dry");
        ingredientRequest.setInitialQuantity(new BigDecimal("5.0"));
        ingredientRequest.setQuantity(new BigDecimal("5.0"));
        ingredientRequest.setUnit("kg");
        ingredientRequest.setExpiryDate(LocalDate.now().plusDays(30));
        ingredientRequest.setNotifyDaysBefore(5);

        ingredientId = ingredientService.createIngredient(ingredientRequest, employee).getId();
    }

    @Test
    void createAndQueryHistory_shouldWork() {
        UsageHistoryRequest request = new UsageHistoryRequest();
        request.setIngredientId(ingredientId);
        request.setActionType(UsageActionType.ADJUSTED);
        request.setQuantityBefore(new BigDecimal("5.0"));
        request.setQuantityAfter(new BigDecimal("4.8"));
        request.setQuantityChanged(new BigDecimal("0.2"));
        request.setNote("Manual audit");

        var created = usageHistoryService.createHistory(request, employee);
        assertEquals(ingredientId, created.getIngredientId());
        assertEquals(UsageActionType.ADJUSTED, created.getActionType());

        var histories = usageHistoryService.getHistories(restaurant.getId(), ingredientId, "ADJUSTED", manager);
        assertEquals(1, histories.stream().filter(item -> item.getId().equals(created.getId())).count());
    }

    @Test
    void employeeCannotReadHistoryReports() {
        assertThrows(ForbiddenException.class,
                () -> usageHistoryService.getHistories(restaurant.getId(), null, null, employee));
    }

    @Test
    void histories_includePerformerName_filteredByIngredient_newestFirst() {
        IngredientRequest other = new IngredientRequest();
        other.setRestaurantId(restaurant.getId());
        other.setName("Coconut milk");
        other.setCategory("dry");
        other.setInitialQuantity(new BigDecimal("2.0"));
        other.setQuantity(new BigDecimal("2.0"));
        other.setUnit("box");
        other.setExpiryDate(LocalDate.now().plusDays(10));
        other.setNotifyDaysBefore(2);
        String otherId = ingredientService.createIngredient(other, manager).getId();

        QuantityChangeRequest consume = new QuantityChangeRequest();
        consume.setQuantity(new BigDecimal("1.0"));
        ingredientService.consumeIngredient(ingredientId, consume, employee);

        var histories = usageHistoryService.getHistories(restaurant.getId(), ingredientId, null, manager);

        assertEquals(2, histories.size()); // ADDED + CONSUMED for palm sugar only
        assertTrue(histories.stream().allMatch(item -> item.getIngredientId().equals(ingredientId)));
        assertTrue(histories.stream().noneMatch(item -> item.getIngredientId().equals(otherId)));
        assertTrue(!histories.get(0).getPerformedAt().isBefore(histories.get(1).getPerformedAt()));
        assertTrue(histories.stream().allMatch(item -> "Employee".equals(item.getPerformedByName())));

        var consumed = usageHistoryService.getHistories(restaurant.getId(), null, "consumed", manager);
        assertEquals(1, consumed.size());
        assertEquals(UsageActionType.CONSUMED, consumed.get(0).getActionType());

        assertTrue(usageHistoryService.getHistories(restaurant.getId(), null, "NOT_A_TYPE", manager).isEmpty());
    }

    @Test
    void performerName_stillResolvedAfterMemberLeavesRestaurant() {
        employee.setRestaurantId(null);
        appUserRepository.save(employee);

        var histories = usageHistoryService.getHistories(restaurant.getId(), ingredientId, "ADDED", manager);
        assertEquals("Employee", histories.get(0).getPerformedByName());
        assertEquals("Employee", usageHistoryService.getHistoryById(histories.get(0).getId(), manager).getPerformedByName());
    }
}
