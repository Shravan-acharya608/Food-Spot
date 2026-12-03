package com.foodspot.repository;

import com.foodspot.model.MenuCategory;
import com.foodspot.model.MenuItem;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class MenuRepository {

    public static final String CATEGORIES = "menuCategories";
    public static final String ITEMS = "menuItems";

    private final FirestoreRepositorySupport support;

    public MenuRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public List<MenuCategory> findCategories(String restaurantId) {
        List<MenuCategory> list = support.getSubCollection(RestaurantRepository.COLLECTION, restaurantId, CATEGORIES, MenuCategory.class);
        list.sort(Comparator.comparingInt(MenuCategory::getDisplayOrder));
        return list;
    }

    public Optional<MenuCategory> findCategoryById(String restaurantId, String categoryId) {
        return support.getSubDoc(RestaurantRepository.COLLECTION, restaurantId, CATEGORIES, categoryId, MenuCategory.class);
    }

    public MenuCategory saveCategory(String restaurantId, MenuCategory category) {
        support.setSubDoc(RestaurantRepository.COLLECTION, restaurantId, CATEGORIES, category.getId(), category);
        return category;
    }

    public void deleteCategory(String restaurantId, String categoryId) {
        support.deleteSubDoc(RestaurantRepository.COLLECTION, restaurantId, CATEGORIES, categoryId);
    }

    public List<MenuItem> findItems(String restaurantId) {
        return support.getSubCollection(RestaurantRepository.COLLECTION, restaurantId, ITEMS, MenuItem.class);
    }

    public Optional<MenuItem> findItemById(String restaurantId, String itemId) {
        return support.getSubDoc(RestaurantRepository.COLLECTION, restaurantId, ITEMS, itemId, MenuItem.class);
    }

    public MenuItem saveItem(String restaurantId, MenuItem item) {
        support.setSubDoc(RestaurantRepository.COLLECTION, restaurantId, ITEMS, item.getId(), item);
        return item;
    }

    public void deleteItem(String restaurantId, String itemId) {
        support.deleteSubDoc(RestaurantRepository.COLLECTION, restaurantId, ITEMS, itemId);
    }
}
