package com.app.expiry_system.suggestion.service;

import com.app.expiry_system.common.exception.ForbiddenException;
import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.ingredient.entity.Ingredient;
import com.app.expiry_system.ingredient.entity.IngredientStatus;
import com.app.expiry_system.ingredient.repository.IngredientRepository;
import com.app.expiry_system.restaurant.entity.Restaurant;
import com.app.expiry_system.restaurant.repository.RestaurantRepository;
import com.app.expiry_system.suggestion.dto.IngredientMenuSuggestionResponse;
import com.app.expiry_system.suggestion.dto.MenuSuggestionRequest;
import com.app.expiry_system.suggestion.dto.MenuSuggestionResponse;
import com.app.expiry_system.suggestion.dto.NearExpiryIngredientResponse;
import com.app.expiry_system.suggestion.dto.NearExpiryIngredientSuggestionResponse;
import com.app.expiry_system.suggestion.dto.SuggestedMenuResponse;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class SuggestionService {

    private static final int DEFAULT_MAX_MENUS = 5;
    private static final int NEAR_EXPIRY_MENU_LIMIT = 3;
    private static final String MENU_SYSTEM_PROMPT = """
            You are a restaurant inventory menu suggestion assistant.
            Return only valid JSON. Do not include markdown, comments, or extra text.
            The JSON schema must be:
            {
              "menus": [
                {
                  "menuName": "string",
                  "description": "string",
                  "ingredientsRequired": ["string"],
                  "ingredientsInStock": ["string"],
                  "missingIngredients": ["string"],
                  "steps": ["string"],
                  "priority": "HIGH|MEDIUM|LOW",
                  "reason": "string"
                }
              ]
            }
            """;

    private final IngredientRepository ingredientRepository;
    private final RestaurantRepository restaurantRepository;
    private final KkuAiClient kkuAiClient;

    public SuggestionService(IngredientRepository ingredientRepository,
                             RestaurantRepository restaurantRepository,
                             KkuAiClient kkuAiClient) {
        this.ingredientRepository = ingredientRepository;
        this.restaurantRepository = restaurantRepository;
        this.kkuAiClient = kkuAiClient;
    }

    public MenuSuggestionResponse suggestMenus(MenuSuggestionRequest request, AppUser currentUser) {
        Restaurant restaurant = validateRestaurantAccess(request.getRestaurantId(), currentUser);

        List<Ingredient> stock = getAvailableStock(request.getRestaurantId());
        List<String> sourceIngredients = normalizeNames(request.getIngredientNames());
        List<SuggestedMenuResponse> menus = callAi(restaurant, sourceIngredients, stock,
                resolveMaxMenus(request.getMaxMenus()), resolveLanguage(request.getLanguage()));

        return new MenuSuggestionResponse(request.getRestaurantId(), sourceIngredients, menus);
    }

    public IngredientMenuSuggestionResponse suggestMenusByIngredient(String restaurantId, String ingredientName,
                                                                     AppUser currentUser) {
        Restaurant restaurant = validateRestaurantAccess(restaurantId, currentUser);
        if (ingredientName == null || ingredientName.isBlank()) {
            throw new IllegalArgumentException("ingredientName is required");
        }

        List<Ingredient> stock = getAvailableStock(restaurantId);
        String normalizedIngredientName = ingredientName.trim();
        List<SuggestedMenuResponse> menus = callAi(restaurant, List.of(normalizedIngredientName), stock, DEFAULT_MAX_MENUS, "th");

        return new IngredientMenuSuggestionResponse(restaurantId, normalizedIngredientName, menus);
    }

    public NearExpiryIngredientSuggestionResponse getNearExpirySuggestions(String restaurantId,
                                                                           AppUser currentUser) {
        Restaurant restaurant = validateRestaurantAccess(restaurantId, currentUser);

        List<Ingredient> stock = getAvailableStock(restaurantId);
        List<Ingredient> nearExpiry = stock.stream()
                .filter(ingredient -> ingredient.getStatus() == IngredientStatus.ACTIVE)
                .filter(this::isNearExpiry)
                .sorted(Comparator.comparing(Ingredient::getExpiryDate)
                        .thenComparing(Ingredient::getName, String.CASE_INSENSITIVE_ORDER))
                .collect(Collectors.toList());

        List<NearExpiryIngredientResponse> nearExpiryIngredients = nearExpiry.stream()
                .map(ingredient -> new NearExpiryIngredientResponse(
                        ingredient.getId(),
                        ingredient.getName(),
                        ingredient.getCategory(),
                        ingredient.getQuantity(),
                        ingredient.getUnit(),
                        ingredient.getExpiryDate(),
                        daysLeft(ingredient)
                ))
                .collect(Collectors.toList());

        // No near-expiry ingredients: skip the AI call, which requires at least one source ingredient
        List<SuggestedMenuResponse> menus = nearExpiry.isEmpty()
                ? List.of()
                : callAiForNearExpiry(restaurant, nearExpiry, stock);

        return new NearExpiryIngredientSuggestionResponse(restaurantId, nearExpiryIngredients, menus);
    }

    private List<SuggestedMenuResponse> callAiForNearExpiry(Restaurant restaurant, List<Ingredient> nearExpiry,
                                                            List<Ingredient> stock) {
        // nearExpiry is already sorted by expiry date; keep the earliest lot per ingredient name
        Map<String, Long> daysLeftByName = new LinkedHashMap<>();
        nearExpiry.forEach(ingredient -> daysLeftByName.putIfAbsent(ingredient.getName().trim(), daysLeft(ingredient)));
        String nearExpiryList = daysLeftByName.entrySet().stream()
                .map(entry -> "- %s: daysLeft=%d".formatted(entry.getKey(), entry.getValue()))
                .collect(Collectors.joining("\n"));

        String userPrompt = """
                Restaurant type: %s
                Suggest up to %d practical restaurant menu ideas in language: th.
                These ingredients are near expiry (sorted from the most urgent):
                %s
                Current restaurant stock:
                %s
                Rules:
                - Return between 1 and %d menus in total. Do not return an empty menus array.
                - Each menu should combine as many near-expiry ingredients as make sense in one dish.
                - Together, the menus should use as many different near-expiry ingredients as possible,
                  always covering the ones with the lowest daysLeft first.
                - Do not force ingredients that do not go well together; it is fine to leave some unused.
                - Other items from current restaurant stock may be used to complete a menu.
                - ingredientsInStock must only include items from current restaurant stock.
                - missingIngredients should include common items needed but not found in stock.
                - Prefer simple menus that a restaurant kitchen can actually prepare.
                - Menus must match the restaurant type in cooking style, cuisine, and how dishes are served.
                - If the restaurant type is not specified, suggest general menus that most restaurants can serve.
                - priority should be HIGH when the menu uses an ingredient with daysLeft <= 1.
                - reason must name which near-expiry ingredients the menu helps use up.
                """.formatted(formatRestaurantType(restaurant), NEAR_EXPIRY_MENU_LIMIT, nearExpiryList,
                formatStock(stock), NEAR_EXPIRY_MENU_LIMIT);

        return kkuAiClient.suggestMenus(MENU_SYSTEM_PROMPT, userPrompt);
    }

    private List<SuggestedMenuResponse> callAi(Restaurant restaurant, List<String> sourceIngredients,
                                               List<Ingredient> stock, int maxMenus, String language) {
        String userPrompt = """
                Restaurant type: %s
                Suggest up to %d practical restaurant menu ideas in language: %s.
                Prioritize using these source ingredients before they expire: %s.
                Current restaurant stock:
                %s
                Rules:
                - You must return at least 1 menu when source ingredients are provided.
                - Do not return an empty menus array.
                - ingredientsInStock must only include items from current restaurant stock.
                - missingIngredients should include common items needed but not found in stock.
                - Prefer simple menus that a restaurant kitchen can actually prepare.
                - Menus must match the restaurant type in cooking style, cuisine, and how dishes are served.
                - If the restaurant type is not specified, suggest general menus that most restaurants can serve.
                - priority should be HIGH when the source ingredient should be used urgently.
                """.formatted(formatRestaurantType(restaurant), maxMenus, language, String.join(", ", sourceIngredients), formatStock(stock));

        return kkuAiClient.suggestMenus(MENU_SYSTEM_PROMPT, userPrompt);
    }

    private String formatRestaurantType(Restaurant restaurant) {
        String restaurantType = restaurant.getRestaurantType();
        return restaurantType == null || restaurantType.isBlank() ? "not specified" : restaurantType.trim();
    }

    private String formatStock(List<Ingredient> stock) {
        return stock.stream()
                .map(ingredient -> "- %s: %s %s, category=%s, expiryDate=%s, daysLeft=%d"
                        .formatted(ingredient.getName(), ingredient.getQuantity(), ingredient.getUnit(),
                                ingredient.getCategory(), ingredient.getExpiryDate(), daysLeft(ingredient)))
                .collect(Collectors.joining("\n"));
    }

    private List<Ingredient> getAvailableStock(String restaurantId) {
        return ingredientRepository.findByRestaurantId(restaurantId).stream()
                .filter(ingredient -> ingredient.getStatus() != IngredientStatus.DELETED)
                .filter(ingredient -> ingredient.getQuantity().signum() > 0)
                .collect(Collectors.toList());
    }

    private List<String> normalizeNames(List<String> names) {
        return names.stream()
                .map(String::trim)
                .filter(name -> !name.isBlank())
                .distinct()
                .collect(Collectors.toList());
    }

    public Restaurant validateRestaurantAccess(String restaurantId, AppUser currentUser) {
        if (restaurantId == null || restaurantId.isBlank()) {
            throw new IllegalArgumentException("restaurantId is required");
        }
        if (currentUser.getRestaurantId() == null || currentUser.getRestaurantId().isBlank()) {
            throw new IllegalArgumentException("User is not assigned to any restaurant");
        }
        if (!restaurantId.equals(currentUser.getRestaurantId())) {
            throw new ForbiddenException("Unauthorized to access this restaurant");
        }
        return restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new IllegalArgumentException("Restaurant not found"));
    }

    private boolean isNearExpiry(Ingredient ingredient) {
        long daysLeft = daysLeft(ingredient);
        return daysLeft >= 0 && daysLeft <= ingredient.getNotifyDaysBefore();
    }

    private long daysLeft(Ingredient ingredient) {
        return ChronoUnit.DAYS.between(LocalDate.now(), ingredient.getExpiryDate());
    }

    private int resolveMaxMenus(Integer maxMenus) {
        return maxMenus == null ? DEFAULT_MAX_MENUS : maxMenus;
    }

    private String resolveLanguage(String language) {
        if (language == null || language.isBlank()) {
            return "th";
        }
        return language.trim().toLowerCase(Locale.ROOT);
    }
}
