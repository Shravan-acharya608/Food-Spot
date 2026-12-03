package com.foodspot.controller;

import com.foodspot.dto.ApiResponse;
import com.foodspot.dto.MenuCategoryRequest;
import com.foodspot.dto.MenuItemRequest;
import com.foodspot.model.MenuCategory;
import com.foodspot.model.MenuItem;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.MenuService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/restaurants/{restaurantId}")
public class MenuController {

    private final MenuService menuService;
    private final PermissionGuard permissionGuard;

    public MenuController(MenuService menuService, PermissionGuard permissionGuard) {
        this.menuService = menuService;
        this.permissionGuard = permissionGuard;
    }

    @GetMapping("/menu")
    public ApiResponse<Map<String, Object>> publicMenu(@PathVariable String restaurantId) {
        return ApiResponse.ok(menuService.getPublicMenu(restaurantId));
    }

    @GetMapping("/menu/manage")
    public ApiResponse<Map<String, Object>> manageMenu(@PathVariable String restaurantId) {
        return ApiResponse.ok(menuService.getManageMenu(permissionGuard.currentUser(), restaurantId));
    }

    @PostMapping("/categories")
    public ApiResponse<MenuCategory> createCategory(
            @PathVariable String restaurantId,
            @Valid @RequestBody MenuCategoryRequest req) {
        return ApiResponse.ok("Category created", menuService.createCategory(permissionGuard.currentUser(), restaurantId, req));
    }

    @PutMapping("/categories/{categoryId}")
    public ApiResponse<MenuCategory> updateCategory(
            @PathVariable String restaurantId,
            @PathVariable String categoryId,
            @Valid @RequestBody MenuCategoryRequest req) {
        return ApiResponse.ok("Category updated", menuService.updateCategory(permissionGuard.currentUser(), restaurantId, categoryId, req));
    }

    @DeleteMapping("/categories/{categoryId}")
    public ApiResponse<Void> deleteCategory(@PathVariable String restaurantId, @PathVariable String categoryId) {
        menuService.deleteCategory(permissionGuard.currentUser(), restaurantId, categoryId);
        return ApiResponse.ok("Category deleted", null);
    }

    @PostMapping("/menu-items")
    public ApiResponse<MenuItem> createItem(
            @PathVariable String restaurantId,
            @Valid @RequestBody MenuItemRequest req) {
        return ApiResponse.ok("Menu item created", menuService.createItem(permissionGuard.currentUser(), restaurantId, req));
    }

    @PutMapping("/menu-items/{itemId}")
    public ApiResponse<MenuItem> updateItem(
            @PathVariable String restaurantId,
            @PathVariable String itemId,
            @Valid @RequestBody MenuItemRequest req) {
        return ApiResponse.ok("Menu item updated", menuService.updateItem(permissionGuard.currentUser(), restaurantId, itemId, req));
    }

    @DeleteMapping("/menu-items/{itemId}")
    public ApiResponse<Void> deleteItem(@PathVariable String restaurantId, @PathVariable String itemId) {
        menuService.deleteItem(permissionGuard.currentUser(), restaurantId, itemId);
        return ApiResponse.ok("Menu item deleted", null);
    }
}
