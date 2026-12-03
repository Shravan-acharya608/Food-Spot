package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.IngredientRequest;
import com.foodspot.dto.InventoryTransactionRequest;
import com.foodspot.dto.RecipeRequest;
import com.foodspot.model.Ingredient;
import com.foodspot.model.InventoryTransaction;
import com.foodspot.model.Recipe;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.InventoryService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/restaurant")
public class InventoryController {

    private final InventoryService inventoryService;
    private final PermissionGuard permissionGuard;

    public InventoryController(InventoryService inventoryService, PermissionGuard permissionGuard) {
        this.inventoryService = inventoryService;
        this.permissionGuard = permissionGuard;
    }

    @GetMapping("/inventory")
    public ApiResponse<List<Ingredient>> listInventory(@RequestParam String restaurantId) {
        return ApiResponse.ok(inventoryService.listIngredients(permissionGuard.currentUser(), restaurantId));
    }

    @GetMapping("/inventory/low-stock")
    public ApiResponse<List<Ingredient>> lowStock(@RequestParam String restaurantId) {
        return ApiResponse.ok(inventoryService.listLowStock(permissionGuard.currentUser(), restaurantId));
    }

    @PostMapping("/inventory")
    public ApiResponse<Ingredient> createIngredient(@Valid @RequestBody IngredientRequest req) {
        return ApiResponse.ok("Ingredient added", inventoryService.createIngredient(permissionGuard.currentUser(), req));
    }

    @PutMapping("/inventory/{ingredientId}")
    public ApiResponse<Ingredient> updateIngredient(
            @PathVariable String ingredientId,
            @Valid @RequestBody IngredientRequest req) {
        return ApiResponse.ok("Ingredient updated", inventoryService.updateIngredient(permissionGuard.currentUser(), ingredientId, req));
    }

    @GetMapping("/inventory/transactions")
    public ApiResponse<List<InventoryTransaction>> listTransactions(@RequestParam String restaurantId) {
        return ApiResponse.ok(inventoryService.listTransactions(permissionGuard.currentUser(), restaurantId));
    }

    @PostMapping("/inventory/transactions")
    public ApiResponse<InventoryTransaction> recordTransaction(@Valid @RequestBody InventoryTransactionRequest req) {
        return ApiResponse.ok("Inventory transaction recorded", inventoryService.recordTransaction(permissionGuard.currentUser(), req));
    }

    @GetMapping("/recipes")
    public ApiResponse<List<Recipe>> listRecipes(@RequestParam String restaurantId) {
        return ApiResponse.ok(inventoryService.listRecipes(permissionGuard.currentUser(), restaurantId));
    }

    @PostMapping("/recipes")
    public ApiResponse<Recipe> saveRecipe(@Valid @RequestBody RecipeRequest req) {
        return ApiResponse.ok("Recipe saved", inventoryService.saveRecipe(permissionGuard.currentUser(), req));
    }
}
