package com.app.expiry_system.suggestion.controller;

import com.app.expiry_system.auth.security.AppUserPrincipal;
import com.app.expiry_system.suggestion.dto.IngredientMenuSuggestionResponse;
import com.app.expiry_system.suggestion.dto.MenuCostRequest;
import com.app.expiry_system.suggestion.dto.MenuCostResponse;
import com.app.expiry_system.suggestion.dto.MenuSuggestionRequest;
import com.app.expiry_system.suggestion.dto.MenuSuggestionResponse;
import com.app.expiry_system.suggestion.dto.NearExpiryIngredientSuggestionResponse;
import com.app.expiry_system.suggestion.service.MenuCostService;
import com.app.expiry_system.suggestion.service.SuggestionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/suggestions")
@Tag(name = "Suggestions")
@SecurityRequirement(name = "bearerAuth")
public class SuggestionController {

    private final SuggestionService suggestionService;
    private final MenuCostService menuCostService;

    public SuggestionController(SuggestionService suggestionService, MenuCostService menuCostService) {
        this.suggestionService = suggestionService;
        this.menuCostService = menuCostService;
    }

    @PostMapping("/menu")
    @Operation(summary = "Suggest menus from selected ingredients", description = "Roles: Manager, Employee")
    public ResponseEntity<MenuSuggestionResponse> suggestMenus(
            @Valid @RequestBody MenuSuggestionRequest request,
            @AuthenticationPrincipal AppUserPrincipal principal) {
        return ResponseEntity.ok(suggestionService.suggestMenus(request, principal.getUser()));
    }

    @GetMapping("/ingredients/near-expiry")
    @Operation(summary = "Get near-expiry ingredients with menu suggestions",
            description = "Roles: Manager, Employee. Sends all near-expiry ingredients and the kitchen stock to AI in one call "
                    + "and returns up to 3 menus that use the most urgent ingredients first; menus is empty when nothing is near expiry.")
    public ResponseEntity<NearExpiryIngredientSuggestionResponse> getNearExpirySuggestions(
            @RequestParam String restaurantId,
            @AuthenticationPrincipal AppUserPrincipal principal) {
        return ResponseEntity.ok(suggestionService.getNearExpirySuggestions(restaurantId, principal.getUser()));
    }

    @GetMapping("/menu/{ingredientName}")
    @Operation(summary = "Suggest menus by ingredient name", description = "Roles: Manager, Employee")
    public ResponseEntity<IngredientMenuSuggestionResponse> suggestMenusByIngredient(
            @PathVariable String ingredientName,
            @RequestParam String restaurantId,
            @AuthenticationPrincipal AppUserPrincipal principal) {
        return ResponseEntity.ok(suggestionService.suggestMenusByIngredient(restaurantId, ingredientName, principal.getUser()));
    }

    @PostMapping("/menu-cost")
    @Operation(summary = "Estimate the cost of buying a menu's missing ingredients",
            description = "Roles: Manager, Employee. Uses daily retail prices from the Ministry of Commerce; "
                    + "items lists only priced ingredients; the rest are listed by name in unpricedIngredients and excluded from totals.")
    public ResponseEntity<MenuCostResponse> estimateMenuCost(
            @Valid @RequestBody MenuCostRequest request,
            @AuthenticationPrincipal AppUserPrincipal principal) {
        return ResponseEntity.ok(menuCostService.estimateCost(request, principal.getUser()));
    }
}
