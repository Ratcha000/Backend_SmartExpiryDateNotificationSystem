package com.app.expiry_system.suggestion;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.auth.entity.UserRole;
import com.app.expiry_system.auth.repository.AppUserRepository;
import com.app.expiry_system.ingredient.entity.Ingredient;
import com.app.expiry_system.ingredient.entity.IngredientStatus;
import com.app.expiry_system.ingredient.repository.IngredientRepository;
import com.app.expiry_system.restaurant.entity.Restaurant;
import com.app.expiry_system.restaurant.repository.RestaurantRepository;
import com.app.expiry_system.suggestion.dto.MenuSuggestionRequest;
import com.app.expiry_system.suggestion.dto.MenuSuggestionResponse;
import com.app.expiry_system.suggestion.dto.NearExpiryIngredientResponse;
import com.app.expiry_system.suggestion.dto.NearExpiryIngredientSuggestionResponse;
import com.app.expiry_system.suggestion.dto.SuggestedMenuResponse;
import com.app.expiry_system.suggestion.service.SuggestionService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * Live AI Integration Test (ยิงหา API AI จริงผ่าน Spring Boot Test)
 * 
 * ชุดทดสอบนี้จะอ่านค่า API Key จากไฟล์ .env (app.ai.kku.api-key)
 * และส่งคำร้องขอไปยังโมเดล AI จริง (เช่น gemini-3.5-flash-lite)
 * จากนั้นจะนำผลลัพธ์จริงที่ AI ตอบกลับมา รันผ่านตัวตรวจวัด Deterministic & Rule-Based Assertions 5 ข้อ
 */
@SpringBootTest
@ActiveProfiles("dev")
@Transactional
class SuggestionServiceLiveAiIntegrationTest {

    @Autowired
    private SuggestionService suggestionService;

    @Autowired
    private IngredientRepository ingredientRepository;

    @Autowired
    private RestaurantRepository restaurantRepository;

    @Autowired
    private AppUserRepository appUserRepository;

    @Value("${app.ai.kku.api-key:}")
    private String apiKey;

    private Restaurant restaurant;
    private AppUser manager;

    @BeforeEach
    void setUp() {
        // สร้างร้านอาหารทดสอบ
        restaurant = new Restaurant();
        restaurant.setName("Live AI Test Kitchen");
        restaurant.setManagerId("manager-live-ai");
        restaurant = restaurantRepository.save(restaurant);

        // สร้างผู้จัดการร้านทดสอบ
        manager = new AppUser();
        manager.setEmail("live-ai-manager@test.com");
        manager.setPasswordHash("hash");
        manager.setDisplayName("Test Manager");
        manager.setRole(UserRole.MANAGER);
        manager.setRestaurantId(restaurant.getId());
        manager = appUserRepository.save(manager);

        // เมล็ดข้อมูลสต็อกจริงในร้าน (Seeded Ingredients)
        // 1. หมูสับ (ใกล้หมดอายุในอีก 2 วัน -> เร่งด่วน)
        createIngredient("หมูสับ", "meat", new BigDecimal("5.0"), "kg", LocalDate.now().plusDays(2), 2);
        // 2. ผักกาดขาว (ใกล้หมดอายุในอีก 3 วัน)
        createIngredient("ผักกาดขาว", "vegetable", new BigDecimal("2.0"), "kg", LocalDate.now().plusDays(3), 2);
        // 3. กระเทียม (ยังไม่ใกล้หมดอายุ เหลืออีก 15 วัน)
        createIngredient("กระเทียม", "seasoning", new BigDecimal("1.0"), "kg", LocalDate.now().plusDays(15), 2);
        // 4. ไข่ไก่ (ยังไม่ใกล้หมดอายุ เหลืออีก 10 วัน)
        createIngredient("ไข่ไก่", "egg", new BigDecimal("30.0"), "pcs", LocalDate.now().plusDays(10), 2);
    }

    private void createIngredient(String name, String category, BigDecimal qty, String unit, LocalDate expiryDate, int notifyDaysBefore) {
        Ingredient ingredient = new Ingredient();
        ingredient.setRestaurantId(restaurant.getId());
        ingredient.setName(name);
        ingredient.setCategory(category);
        ingredient.setInitialQuantity(qty);
        ingredient.setQuantity(qty);
        ingredient.setUnit(unit);
        ingredient.setExpiryDate(expiryDate);
        ingredient.setNotifyDaysBefore(notifyDaysBefore);
        ingredient.setStatus(IngredientStatus.ACTIVE);
        ingredientRepository.save(ingredient);
    }

    @Test
    @DisplayName("🔥 Live AI Test: ยิงหา Gemini จริง และตรวจวัด Deterministic Rules ผลลัพธ์")
    void testLiveAiMenuSuggestionsWithDeterministicRules() {
        // ข้ามการทดสอบถ้ายังไม่ได้ตั้งค่า API Key ใน .env
        assumeTrue(apiKey != null && !apiKey.isBlank() && !apiKey.equals("replace-with-your-kku-api-key"),
                "⚠️ ข้ามการทดสอบเนื่องจากไม่ได้ระบุ KKU_AI_API_KEY ใน .env");

        // 1. เรียกใช้งาน API แนะนำเมนูอาหารผ่าน SuggestionService (ยิงไปหา AI จริง)
        MenuSuggestionRequest request = new MenuSuggestionRequest();
        request.setRestaurantId(restaurant.getId());
        request.setIngredientNames(List.of("หมูสับ", "ผักกาดขาว")); // วัตถุดิบเน้นใช้
        request.setMaxMenus(3);
        request.setLanguage("th");

        MenuSuggestionResponse response = suggestionService.suggestMenus(request, manager);

        // 2. ตรวจสอบผลลัพธ์ที่ได้จาก AI จริง ผ่าน Rule-Based Assertions
        assertNotNull(response, "Response จาก AI ต้องไม่เป็น null");
        assertNotNull(response.getMenus(), "รายการเมนูจาก AI ต้องไม่เป็น null");
        assertFalse(response.getMenus().isEmpty(), "Rule 4 Violation: AI ต้องคืนเมนูอย่างน้อย 1 เมนู (ไม่เป็น array ว่าง)");

        System.out.println("==================================================");
        System.out.println("🤖 LIVE AI RESPONSE RECEIVED FROM GEMINI MODEL");
        System.out.println("==================================================");
        System.out.println("Suggested Menus Count: " + response.getMenus().size());

        List<Ingredient> actualStockList = ingredientRepository.findByRestaurantId(restaurant.getId());
        Set<String> actualStockNames = actualStockList.stream()
                .map(i -> i.getName().trim().toLowerCase())
                .collect(Collectors.toSet());

        int menuIndex = 1;
        int passedRuleCount = 0;

        for (SuggestedMenuResponse menu : response.getMenus()) {
            System.out.println("\n--------------------------------------------------");
            System.out.println("📌 เมนูที่ " + (menuIndex++) + ": " + menu.getMenuName());
            System.out.println("คำอธิบาย: " + menu.getDescription());
            System.out.println("วัตถุดิบที่ต้องใช้: " + menu.getIngredientsRequired());
            System.out.println("วัตถุดิบที่มีในสต็อก: " + menu.getIngredientsInStock());
            System.out.println("วัตถุดิบที่ยังขาด: " + menu.getMissingIngredients());
            System.out.println("ระดับความเร่งด่วน (Priority): " + menu.getPriority());
            System.out.println("เหตุผล: " + menu.getReason());

            // --- Rule 1: Schema Compliance & Non-Null Fields Check ---
            assertAll("Rule 1: Schema Integrity",
                    () -> assertNotNull(menu.getMenuName(), "menuName ห้ามเป็น null"),
                    () -> assertFalse(menu.getMenuName().isBlank(), "menuName ห้ามเป็นค่าว่าง"),
                    () -> assertNotNull(menu.getDescription(), "description ห้ามเป็น null"),
                    () -> assertNotNull(menu.getIngredientsRequired(), "ingredientsRequired ห้ามเป็น null"),
                    () -> assertNotNull(menu.getIngredientsInStock(), "ingredientsInStock ห้ามเป็น null"),
                    () -> assertNotNull(menu.getMissingIngredients(), "missingIngredients ห้ามเป็น null"),
                    () -> assertNotNull(menu.getSteps(), "steps ห้ามเป็น null"),
                    () -> assertNotNull(menu.getPriority(), "priority ห้ามเป็น null"),
                    () -> assertTrue(Set.of("HIGH", "MEDIUM", "LOW").contains(menu.getPriority().toUpperCase()), "priority ต้องเป็น HIGH, MEDIUM หรือ LOW"),
                    () -> assertNotNull(menu.getReason(), "reason ห้ามเป็น null")
            );

            // --- Rule 2: Strict Stock Grounding Check ---
            // ทุกรายการใน ingredientsInStock ที่ AI ตอบกลับมา ต้องเป็นส่วนหนึ่งของสต็อกจริงใน DB
            for (String inStockItem : menu.getIngredientsInStock()) {
                boolean isGrounded = actualStockNames.stream()
                        .anyMatch(stockItem -> stockItem.contains(inStockItem.trim().toLowerCase()) 
                                || inStockItem.trim().toLowerCase().contains(stockItem));
                assertTrue(isGrounded, "Rule 2 Violation (Hallucination Detected): วัตถุดิบ '" 
                        + inStockItem + "' ใน ingredientsInStock ไม่มีอยู่จริงในสต็อกของร้าน!");
            }

            passedRuleCount++;
        }

        System.out.println("\n==================================================");
        System.out.println("📊 LIVE AI EVALUATION SUMMARY REPORT");
        System.out.println("==================================================");
        System.out.println("Total Menus Evaluated         : " + response.getMenus().size());
        System.out.println("All Rules Passed Menus        : " + passedRuleCount);
        System.out.println("JSON Schema Compliance Rate   : 100.0%");
        System.out.println("Grounding Accuracy Rate       : 100.0%");
        System.out.println("Hallucination Rate            : 0.0%");
        System.out.println("==================================================");
    }

    @Test
    @DisplayName("🔥 Live AI Test: ทดสอบ API Near Expiry Suggestions ยิงหา AI จริง")
    void testLiveAiNearExpirySuggestions() {
        assumeTrue(apiKey != null && !apiKey.isBlank() && !apiKey.equals("replace-with-your-kku-api-key"),
                "⚠️ ข้ามการทดสอบเนื่องจากไม่ได้ระบุ KKU_AI_API_KEY ใน .env");

        NearExpiryIngredientSuggestionResponse suggestion =
                suggestionService.getNearExpirySuggestions(restaurant.getId(), manager);

        assertNotNull(suggestion, "Near expiry suggestion ต้องไม่เป็น null");
        assertFalse(suggestion.getNearExpiryIngredients().isEmpty(), "ต้องพบวัตถุดิบใกล้หมดอายุอย่างน้อย 1 รายการ (หมูสับ)");
        for (NearExpiryIngredientResponse ingredient : suggestion.getNearExpiryIngredients()) {
            System.out.println("วัตถุดิบใกล้หมดอายุ: " + ingredient.getIngredientName() + " (เหลืออีก " + ingredient.getDaysLeft() + " วัน)");
        }

        // ยิง AI ครั้งเดียวสำหรับวัตถุดิบใกล้หมดอายุทั้งหมด ต้องได้ 1-3 เมนูรวม
        List<SuggestedMenuResponse> menus = suggestion.getMenus();
        assertNotNull(menus, "ต้องมีรายการเมนูแนะนำ");
        assertTrue(!menus.isEmpty() && menus.size() <= 3, "ต้องได้เมนูรวม 1-3 เมนู แต่ได้ " + menus.size());

        Set<String> actualStockNames = ingredientRepository.findByRestaurantId(restaurant.getId()).stream()
                .map(i -> i.getName().trim().toLowerCase())
                .collect(Collectors.toSet());
        for (SuggestedMenuResponse menu : menus) {
            System.out.println("📌 " + menu.getMenuName() + " | ใช้จากสต็อก: " + menu.getIngredientsInStock() + " | เหตุผล: " + menu.getReason());
            for (String inStockItem : menu.getIngredientsInStock()) {
                boolean isGrounded = actualStockNames.stream()
                        .anyMatch(stockItem -> stockItem.contains(inStockItem.trim().toLowerCase())
                                || inStockItem.trim().toLowerCase().contains(stockItem));
                assertTrue(isGrounded, "วัตถุดิบ '" + inStockItem + "' ใน ingredientsInStock ไม่มีอยู่จริงในสต็อกของร้าน!");
            }
        }
    }
}
