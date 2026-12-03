package com.foodspot.service;

import com.foodspot.dto.MenuCategoryRequest;
import com.foodspot.dto.MenuItemRequest;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.*;
import com.foodspot.repository.MenuRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class MenuService {

    private final MenuRepository menuRepository;
    private final RestaurantService restaurantService;
    private final PermissionGuard permissionGuard;

    public MenuService(MenuRepository menuRepository, RestaurantService restaurantService, PermissionGuard permissionGuard) {
        this.menuRepository = menuRepository;
        this.restaurantService = restaurantService;
        this.permissionGuard = permissionGuard;
    }

    public Map<String, Object> getPublicMenu(String restaurantId) {
        restaurantService.getPublicById(restaurantId);
        List<MenuCategory> categories = menuRepository.findCategories(restaurantId).stream()
                .filter(MenuCategory::isActive)
                .toList();
        List<MenuItem> items = menuRepository.findItems(restaurantId).stream()
                .filter(i -> i.getAvailability() != MenuItemAvailability.HIDDEN)
                .toList();
        return Map.of("categories", categories, "items", items);
    }

    public Map<String, Object> getManageMenu(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_MENU);
        return Map.of(
                "categories", menuRepository.findCategories(restaurantId),
                "items", menuRepository.findItems(restaurantId)
        );
    }

    public MenuCategory createCategory(AuthenticatedUser user, String restaurantId, MenuCategoryRequest req) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_MENU);
        MenuCategory cat = new MenuCategory();
        cat.setId(IdGenerator.shortId("cat"));
        cat.setRestaurantId(restaurantId);
        cat.setName(req.getName().trim());
        cat.setDescription(req.getDescription());
        cat.setDisplayOrder(req.getDisplayOrder());
        cat.setActive(req.isActive());
        return menuRepository.saveCategory(restaurantId, cat);
    }

    public MenuCategory updateCategory(AuthenticatedUser user, String restaurantId, String categoryId, MenuCategoryRequest req) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_MENU);
        MenuCategory cat = menuRepository.findCategoryById(restaurantId, categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
        cat.setName(req.getName().trim());
        cat.setDescription(req.getDescription());
        cat.setDisplayOrder(req.getDisplayOrder());
        cat.setActive(req.isActive());
        return menuRepository.saveCategory(restaurantId, cat);
    }

    public void deleteCategory(AuthenticatedUser user, String restaurantId, String categoryId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_MENU);
        menuRepository.findCategoryById(restaurantId, categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
        menuRepository.deleteCategory(restaurantId, categoryId);
    }

    public MenuItem createItem(AuthenticatedUser user, String restaurantId, MenuItemRequest req) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_MENU);
        menuRepository.findCategoryById(restaurantId, req.getCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Menu category not found"));

        long now = System.currentTimeMillis();
        MenuItem item = new MenuItem();
        item.setId(IdGenerator.shortId("item"));
        item.setRestaurantId(restaurantId);
        applyItemFields(item, req);
        item.setCreatedAt(now);
        item.setUpdatedAt(now);
        return menuRepository.saveItem(restaurantId, item);
    }

    public MenuItem updateItem(AuthenticatedUser user, String restaurantId, String itemId, MenuItemRequest req) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_MENU);
        MenuItem item = menuRepository.findItemById(restaurantId, itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Menu item not found"));
        applyItemFields(item, req);
        item.setUpdatedAt(System.currentTimeMillis());
        return menuRepository.saveItem(restaurantId, item);
    }

    public void deleteItem(AuthenticatedUser user, String restaurantId, String itemId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_MENU);
        menuRepository.findItemById(restaurantId, itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Menu item not found"));
        menuRepository.deleteItem(restaurantId, itemId);
    }

    private void applyItemFields(MenuItem item, MenuItemRequest req) {
        item.setCategoryId(req.getCategoryId());
        item.setName(req.getName().trim());
        item.setDescription(req.getDescription());
        item.setImageUrl(req.getImageUrl());
        item.setPrice(MoneyUtils.round(req.getPrice()));
        item.setFoodType(req.getFoodType());
        item.setPreparationTimeMinutes(req.getPreparationTimeMinutes());
        item.setAvailability(req.getAvailability());
        item.setCustomizationGroups(req.getCustomizationGroups());
        item.setAddOns(req.getAddOns());
        item.setSpiceLevels(req.getSpiceLevels());
        item.setAllergenInformation(req.getAllergenInformation());
        item.setPopular(req.isPopular());
    }
}
