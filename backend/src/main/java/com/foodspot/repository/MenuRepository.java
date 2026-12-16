package com.foodspot.repository;

import com.foodspot.model.MenuCategory;
import com.foodspot.model.MenuItem;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class MenuRepository {

    public static final String CATEGORIES = "menuCategories";
    public static final String ITEMS = "menuItems";
    private static final long CACHE_TTL_MS = 30_000L;

    private record CacheEntry<T>(T value, long expiresAt) {
        boolean expired() { return System.currentTimeMillis() > expiresAt; }
    }

    private final FirestoreRepositorySupport support;
    private final Map<String, CacheEntry<List<MenuCategory>>> categoryCache = new ConcurrentHashMap<>();
    private final Map<String, CacheEntry<List<MenuItem>>> itemCache = new ConcurrentHashMap<>();

    public MenuRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public List<MenuCategory> findCategories(String restaurantId) {
        CacheEntry<List<MenuCategory>> cached = categoryCache.get(restaurantId);
        if (cached != null && !cached.expired()) {
            return new ArrayList<>(cached.value());
        }
        List<MenuCategory> list = support.getSubCollection(RestaurantRepository.COLLECTION, restaurantId, CATEGORIES, MenuCategory.class);
        list.sort(Comparator.comparingInt(MenuCategory::getDisplayOrder));
        categoryCache.put(restaurantId, new CacheEntry<>(List.copyOf(list), System.currentTimeMillis() + CACHE_TTL_MS));
        return list;
    }

    public Optional<MenuCategory> findCategoryById(String restaurantId, String categoryId) {
        return support.getSubDoc(RestaurantRepository.COLLECTION, restaurantId, CATEGORIES, categoryId, MenuCategory.class);
    }

    public MenuCategory saveCategory(String restaurantId, MenuCategory category) {
        support.setSubDoc(RestaurantRepository.COLLECTION, restaurantId, CATEGORIES, category.getId(), category);
        categoryCache.remove(restaurantId);
        return category;
    }

    public void deleteCategory(String restaurantId, String categoryId) {
        support.deleteSubDoc(RestaurantRepository.COLLECTION, restaurantId, CATEGORIES, categoryId);
        categoryCache.remove(restaurantId);
    }

    public List<MenuItem> findItems(String restaurantId) {
        CacheEntry<List<MenuItem>> cached = itemCache.get(restaurantId);
        if (cached != null && !cached.expired()) {
            return new ArrayList<>(cached.value());
        }
        List<MenuItem> loaded = support.getSubCollection(RestaurantRepository.COLLECTION, restaurantId, ITEMS, MenuItem.class);
        itemCache.put(restaurantId, new CacheEntry<>(List.copyOf(loaded), System.currentTimeMillis() + CACHE_TTL_MS));
        return loaded;
    }

    public Optional<MenuItem> findItemById(String restaurantId, String itemId) {
        return support.getSubDoc(RestaurantRepository.COLLECTION, restaurantId, ITEMS, itemId, MenuItem.class);
    }

    public MenuItem saveItem(String restaurantId, MenuItem item) {
        support.setSubDoc(RestaurantRepository.COLLECTION, restaurantId, ITEMS, item.getId(), item);
        itemCache.remove(restaurantId);
        return item;
    }

    public void deleteItem(String restaurantId, String itemId) {
        support.deleteSubDoc(RestaurantRepository.COLLECTION, restaurantId, ITEMS, itemId);
        itemCache.remove(restaurantId);
    }
}
