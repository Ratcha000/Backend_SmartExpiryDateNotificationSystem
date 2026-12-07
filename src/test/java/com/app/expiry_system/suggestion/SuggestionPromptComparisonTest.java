package com.app.expiry_system.suggestion;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.app.expiry_system.ingredient.entity.Ingredient;
import com.app.expiry_system.ingredient.entity.IngredientStatus;
import com.app.expiry_system.ingredient.repository.IngredientRepository;
import com.app.expiry_system.restaurant.entity.Restaurant;
import com.app.expiry_system.restaurant.repository.RestaurantRepository;
import com.app.expiry_system.suggestion.dto.SuggestedMenuResponse;
import com.app.expiry_system.suggestion.service.KkuAiClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * Multi-Prompt Framework Benchmark Test Suite
 * 
 * ชุดทดสอบเปรียบเทียบ 4 เทคนิคการเขียน Prompt โดยรับประเภทร้านอาหาร (Restaurant Type) จากศูนย์กลางข้อมูล
 * เพื่อทดสอบว่าหากเปลี่ยนประเภทร้านอาหาร (เช่น ร้านตามสั่ง, ร้าน Fast Food, ร้าน Fine Dining)
 * แต่ละ Prompt จะปรับเปลี่ยนสไตล์คำแนะนำเมนูและสไตล์การทำอาหารตามประเภทร้านได้อย่างไร
 */
@SpringBootTest
@ActiveProfiles("dev")
@Transactional
class SuggestionPromptComparisonTest {

    @Autowired
    private KkuAiClient kkuAiClient;

    @Autowired
    private IngredientRepository ingredientRepository;

    @Autowired
    private RestaurantRepository restaurantRepository;

    @Value("${app.ai.kku.api-key:}")
    private String apiKey;

    private Restaurant restaurant;
    private String restaurantType; 
    private List<Ingredient> seededStock;

    @BeforeEach
    void setUp() {
        // 1. กำหนดประเภทร้านอาหารตรงกลาง (เปลี่ยนประเภทที่นี่เพื่อทดสอบ: เช่น "ร้านอาหารตามสั่ง", "ร้าน Fast Food", "ร้าน Fine Dining", "ร้านชาบู/หมูกระทะ")
        restaurantType = "Fine Dining";

        // 2. สร้างร้านอาหารทดสอบ
        restaurant = new Restaurant();
        restaurant.setName("Dynamic Restaurant Framework Kitchen");
        restaurant.setManagerId("manager-benchmark-test");
        restaurant = restaurantRepository.save(restaurant);

        // 3. Seed ข้อมูลวัตถุดิบเข้า Database กลาง (ชุดเดียวกันทุกประเภทร้าน — ตัวแปรควบคุม)
        createIngredient("หมูสันใน", "meat", new BigDecimal("5.0"), "kg", LocalDate.now().plusDays(2), 2);
        createIngredient("หน่อไม้ฝรั่ง", "vegetable", new BigDecimal("2.0"), "kg", LocalDate.now().plusDays(3), 2);
        createIngredient("หอมแดง", "seasoning", new BigDecimal("1.0"), "kg", LocalDate.now().plusDays(15), 2);
        createIngredient("ไข่ไก่", "egg", new BigDecimal("30.0"), "pcs", LocalDate.now().plusDays(10), 2);
        // 4. ดึงข้อมูลจาก DB เป็นตัวแปรตรงกลางสำหรับใช้ส่งให้ทุก Prompt
        seededStock = ingredientRepository.findByRestaurantId(restaurant.getId()).stream()
                .filter(i -> i.getStatus() != IngredientStatus.DELETED)
                .collect(Collectors.toList());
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
    @DisplayName(" Benchmark เปรียบเทียบ Prompt 4 Frameworks พร้อมประเภทร้านอาหาร (Restaurant Type Dynamic)")
    void compareIndustryStandardPromptsWithRestaurantType() {
        assumeTrue(apiKey != null && !apiKey.isBlank() && !apiKey.equals("replace-with-your-kku-api-key"),
                " ข้ามการทดสอบเนื่องจากไม่ได้ระบุ KKU_AI_API_KEY ใน .env");

        List<String> sourceIngredientNames = seededStock.stream()
                .filter(i -> daysLeft(i) <= 3)
                .map(Ingredient::getName)
                .collect(Collectors.toList());

        String formattedStockText = formatStock(seededStock);
        List<String> actualStockNames = seededStock.stream().map(Ingredient::getName).collect(Collectors.toList());

        Map<String, List<PromptTestResult>> resultsByType = new LinkedHashMap<>();
        for (String type : RESTAURANT_TYPES) {
            restaurantType = type;
            resultsByType.put(type, runAllPrompts(sourceIngredientNames, formattedStockText, actualStockNames));
        }
        printRestaurantTypeMatrix(resultsByType);
    }

    private static final List<String> RESTAURANT_TYPES = List.of("ร้านอาหารตามสั่ง", "ร้าน Fast Food", "ร้าน Fine Dining");

    private List<PromptTestResult> runAllPrompts(List<String> sourceIngredientNames, String formattedStockText, List<String> actualStockNames) {
        System.out.println("==========================================================================");
        System.out.println("MULTI-FRAMEWORK PROMPT BENCHMARK WITH RESTAURANT TYPE");
        System.out.println("==========================================================================");
        System.out.println(" Shared Restaurant Type from Central Setup : " + restaurantType);
        System.out.println(" Shared Source Ingredients from DB         : " + sourceIngredientNames);
        System.out.println(" Shared Stock Text from DB:\n" + formattedStockText);
        System.out.println("==========================================================================");

        List<PromptTestResult> results = new ArrayList<>();

        // =========================================================================
        // PROMPT 1: Production Prompt (Google Vertex AI Prompt Design Guide)
        // =========================================================================
        String sys1 = """
                You are a restaurant inventory menu suggestion assistant for a %s.
                Return only valid JSON. Do not include markdown, comments, or extra text.
                The JSON schema must be:
                {"menus": [{"menuName": "string", "description": "string", "ingredientsRequired": ["string"], "ingredientsInStock": ["string"], "missingIngredients": ["string"], "steps": ["string"], "priority": "HIGH|MEDIUM|LOW", "reason": "string"}]}
                """.formatted(restaurantType);
        String user1 = """
                Restaurant Category: %s
                Suggest up to 3 practical menu ideas suitable for this restaurant type in language: th.
                Prioritize using these source ingredients before they expire: %s.
                Current restaurant stock:
                %s
                Rules:
                - Recommend menu items that specifically match the restaurant type (%s).
                - You must return at least 1 menu when source ingredients are provided.
                - Do not return an empty menus array.
                - ingredientsInStock must only include items from current restaurant stock.
                - missingIngredients should include common items needed but not found in stock.
                - priority should be HIGH when the source ingredient should be used urgently.
                """.formatted(restaurantType, String.join(", ", sourceIngredientNames), formattedStockText, restaurantType);
        results.add(evaluatePrompt("1. Production (Google System-User)", "Google Vertex AI Prompt Design Guide", sys1, user1, actualStockNames));

        // =========================================================================
        // PROMPT 2: CO-STAR Framework Prompt (GovTech Singapore / Sheila Teo)
        // =========================================================================
        String sys2 = """
                # CONTEXT: You are an expert chef assistant managing a %s inventory.
                # OBJECTIVE: Recommend up to 3 menu items specifically suitable for a %s to minimize food waste.
                # STYLE & TONE: Professional, practical, concise, and aligned with the restaurant style.
                # AUDIENCE: Chefs and kitchen staff of a %s.
                # RESPONSE FORMAT: Strictly output valid JSON matching this schema:
                {"menus": [{"menuName": "string", "description": "string", "ingredientsRequired": ["string"], "ingredientsInStock": ["string"], "missingIngredients": ["string"], "steps": ["string"], "priority": "HIGH|MEDIUM|LOW", "reason": "string"}]}
                """.formatted(restaurantType, restaurantType, restaurantType);
        String user2 = """
                # INPUT DATA:
                Restaurant Type: %s
                Near-expiry ingredients to prioritize: %s
                Current Stock Inventory:
                %s

                # INSTRUCTIONS & CONSTRAINTS:
                1. Ensure recommended menus match the style and menu concepts of a %s.
                2. Prioritize menus using the near-expiry ingredients.
                3. Only include existing stock items in ingredientsInStock.
                4. List required items not in stock under missingIngredients.
                5. Set priority to HIGH for urgent ingredient usage.
                """.formatted(restaurantType, String.join(", ", sourceIngredientNames), formattedStockText, restaurantType);
        results.add(evaluatePrompt("2. CO-STAR Framework", "GovTech Singapore CO-STAR Framework (Sheila Teo)", sys2, user2, actualStockNames));

        // =========================================================================
        // PROMPT 3: Few-Shot Chain-of-Thought (CoT) Prompt (Google Research / Wei et al. 2022)
        // =========================================================================
        String sys3 = """
                You are a reasoning-focused menu advisor for a %s.
                You use step-by-step reasoning (Chain-of-Thought) internally to adapt recipe style to the restaurant category before returning the JSON response.
                Return only valid JSON with the schema:
                {"menus": [{"menuName": "string", "description": "string", "ingredientsRequired": ["string"], "ingredientsInStock": ["string"], "missingIngredients": ["string"], "steps": ["string"], "priority": "HIGH|MEDIUM|LOW", "reason": "string"}]}
                """.formatted(restaurantType);
        String user3 = """
                Example Scenario:
                Restaurant Type: ร้าน Fast Food
                Input Stock: - อกไก่: 2 kg (daysLeft=1), - ผักกาด: 1 kg (daysLeft=5)
                Reasoning: ร้านเป็น Fast Food ต้องเน้นเมนูด่วน เช่น "เบอร์เกอร์ไก่กรอบผักกาดแก้ว" ให้ priority = HIGH.
                
                Now process the current input:
                Restaurant Type: %s
                Near-expiry ingredients: %s
                Current Stock:
                %s
                Rules: Recommend menus that fit %s and ensure ingredientsInStock contains ONLY items listed in current stock.
                """.formatted(restaurantType, String.join(", ", sourceIngredientNames), formattedStockText, restaurantType);
        results.add(evaluatePrompt("3. Few-Shot Chain-of-Thought", "Google Research Chain-of-Thought (Wei et al. 2022)", sys3, user3, actualStockNames));

        // =========================================================================
        // PROMPT 4: XML Tag Context Prompt (Anthropic Claude Prompt Engineering Guide)
        // =========================================================================
        String sys4 = """
                You are an inventory-aware menu generator for a %s.
                Parse the instructions in <instructions>, restaurant category in <restaurant_type>, and reference data in <stock_data>.
                Output valid JSON matching:
                {"menus": [{"menuName": "string", "description": "string", "ingredientsRequired": ["string"], "ingredientsInStock": ["string"], "missingIngredients": ["string"], "steps": ["string"], "priority": "HIGH|MEDIUM|LOW", "reason": "string"}]}
                """.formatted(restaurantType);
        String user4 = """
                <restaurant_type>
                %s
                </restaurant_type>
                <context>
                Target ingredients to consume: %s
                </context>
                <stock_data>
                %s
                </stock_data>
                <instructions>
                1. Generate up to 3 practical recipes in Thai tailored specifically for a <restaurant_type>.
                2. ingredientsInStock MUST only list items from <stock_data>.
                3. Mark priority as HIGH if using urgent ingredients.
                </instructions>
                """.formatted(restaurantType, String.join(", ", sourceIngredientNames), formattedStockText);
        results.add(evaluatePrompt("4. XML Tag Context Prompt", "Anthropic Claude Prompt Engineering Guide", sys4, user4, actualStockNames));

        printFrameworkComparisonTable(results);
        return results;
    }

    private void printRestaurantTypeMatrix(Map<String, List<PromptTestResult>> resultsByType) {
        System.out.println("\n==========================================================================");
        System.out.println(" RESTAURANT TYPE MATRIX (same ingredients, different restaurant type)");
        System.out.println("==========================================================================");
        for (Map.Entry<String, List<PromptTestResult>> entry : resultsByType.entrySet()) {
            System.out.println("\n🏠 " + entry.getKey());
            for (PromptTestResult r : entry.getValue()) {
                String grounding = r.isJsonValid ? String.format("%.1f%%", r.groundingAccuracyRate) : "N/A";
                System.out.printf("  %-36s | JSON=%s | menus=%d | grounding=%s | hallucinations=%s%n",
                        r.label, r.isJsonValid ? "YES" : "FAILED", r.menusCount, grounding,
                        r.hallucinatedItems.isEmpty() ? "None" : String.join(", ", r.hallucinatedItems));
                System.out.println("      เมนู: " + String.join(" / ", r.menuNames));
            }
        }
        System.out.println("==========================================================================\n");
    }

    private PromptTestResult evaluatePrompt(String label, String citation, String systemPrompt, String userPrompt, List<String> actualStockNames) {
        PromptTestResult result = new PromptTestResult();
        result.label = label;
        result.citation = citation;

        System.out.println("\n==========================================================================");
        System.out.println(" TESTING PROMPT: " + label);
        System.out.println(" SOURCE / CITATION: " + citation);
        System.out.println("==========================================================================");

        try {
            List<SuggestedMenuResponse> menus = kkuAiClient.suggestMenus(systemPrompt, userPrompt);
            result.isJsonValid = true;
            result.menusCount = menus != null ? menus.size() : 0;

            if (menus != null && !menus.isEmpty()) {
                Set<String> normalizedStock = actualStockNames.stream().map(String::toLowerCase).collect(Collectors.toSet());
                int totalInStockItemsEvaluated = 0;
                int groundedItems = 0;
                int menuIdx = 1;

                for (SuggestedMenuResponse menu : menus) {
                    result.menuNames.add(menu.getMenuName());
                    System.out.println("\n  >> เมนูที่ " + (menuIdx++) + ": " + menu.getMenuName());
                    System.out.println("     คำอธิบาย            : " + menu.getDescription());
                    System.out.println("     วัตถุดิบที่ต้องใช้      : " + menu.getIngredientsRequired());
                    System.out.println("     วัตถุดิบที่มีในสต็อก    : " + menu.getIngredientsInStock());
                    System.out.println("     วัตถุดิบที่ต้องซื้อเพิ่ม   : " + menu.getMissingIngredients());
                    System.out.println("     ระดับความเร่งด่วน      : " + menu.getPriority());
                    System.out.println("     เหตุผล              : " + menu.getReason());
                    System.out.println("     ขั้นตอนการทำ          : " + menu.getSteps());

                    if (menu.getIngredientsInStock() != null) {
                        for (String item : menu.getIngredientsInStock()) {
                            totalInStockItemsEvaluated++;
                            boolean existsInStock = normalizedStock.stream()
                                    .anyMatch(s -> s.contains(item.trim().toLowerCase()) || item.trim().toLowerCase().contains(s));
                            if (existsInStock) {
                                groundedItems++;
                            } else {
                                result.hallucinatedItems.add(item);
                            }
                        }
                    }
                }

                result.groundingAccuracyRate = totalInStockItemsEvaluated > 0 
                        ? ((double) groundedItems / totalInStockItemsEvaluated) * 100.0 : 0.0;
            }
        } catch (Exception e) {
            System.out.println(" ERROR: " + e.getMessage());
            result.isJsonValid = false;
            result.errorMessage = e.getMessage();
        }

        return result;
    }

    private String formatStock(List<Ingredient> stock) {
        return stock.stream()
                .map(ingredient -> "- %s: %s %s, category=%s, expiryDate=%s, daysLeft=%d"
                        .formatted(ingredient.getName(), ingredient.getQuantity(), ingredient.getUnit(),
                                ingredient.getCategory(), ingredient.getExpiryDate(), daysLeft(ingredient)))
                .collect(Collectors.joining("\n"));
    }

    private long daysLeft(Ingredient ingredient) {
        if (ingredient.getExpiryDate() == null) {
            return 0;
        }
        return ChronoUnit.DAYS.between(LocalDate.now(), ingredient.getExpiryDate());
    }

    private void printFrameworkComparisonTable(List<PromptTestResult> results) {
        System.out.println("\n================================================================================================================================------------------");
        System.out.println(" INDUSTRY-STANDARD PROMPT FRAMEWORKS BENCHMARK SUMMARY TABLE (" + restaurantType + ")");
        System.out.println("================================================================================================================================------------------");
        System.out.printf("%-30s | %-45s | %-11s | %-11s | %-16s | %-15s%n",
                "PROMPT FRAMEWORK", "CITATION / SOURCE", "JSON VALID?", "MENUS COUNT", "GROUNDING ACC %", "HALLUCINATIONS");
        System.out.println("--------------------------------------------------------------------------------------------------------------------------------------------------");

        for (PromptTestResult r : results) {
            String jsonValidStr = r.isJsonValid ? "YES" : "FAILED";
            String groundingStr = r.isJsonValid ? String.format("%.1f%%", r.groundingAccuracyRate) : "N/A";
            String hallucinationStr = r.hallucinatedItems.isEmpty() ? "None (0)" : String.join(", ", r.hallucinatedItems);

            System.out.printf("%-30s | %-45s | %-11s | %-11d | %-16s | %-15s%n",
                    r.label, r.citation, jsonValidStr, r.menusCount, groundingStr, hallucinationStr);
        }

        System.out.println("================================================================================================================================------------------\n");
    }

    private static class PromptTestResult {
        String label;
        String citation;
        boolean isJsonValid = false;
        int menusCount = 0;
        double groundingAccuracyRate = 0.0;
        List<String> hallucinatedItems = new ArrayList<>();
        List<String> menuNames = new ArrayList<>();
        String errorMessage = "";
    }
}


// ./mvnw test -Dtest=SuggestionPromptComparisonTest#compareIndustryStandardPromptsWithRestaurantType

