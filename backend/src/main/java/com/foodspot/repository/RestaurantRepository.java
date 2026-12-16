package com.foodspot.repository;

import com.foodspot.model.Restaurant;
import com.foodspot.model.RestaurantPayoutConfig;
import com.foodspot.model.StaffMember;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class RestaurantRepository {

    public static final String COLLECTION = "restaurants";
    public static final String STAFF = "staff";
    public static final String PAYOUT_CONFIG = "payoutConfig";
    private static final long CACHE_TTL_MS = 30_000L;

    private record CacheEntry<T>(T value, long expiresAt) {
        boolean expired() { return System.currentTimeMillis() > expiresAt; }
    }

    private final FirestoreRepositorySupport support;
    private volatile CacheEntry<List<Restaurant>> allCache;
    private final Map<String, CacheEntry<Optional<Restaurant>>> idCache = new ConcurrentHashMap<>();
    private final Map<String, CacheEntry<Optional<Restaurant>>> slugCache = new ConcurrentHashMap<>();
    private final Map<String, CacheEntry<List<Restaurant>>> ownerCache = new ConcurrentHashMap<>();
    private final Map<String, CacheEntry<Optional<StaffMember>>> staffCache = new ConcurrentHashMap<>();
    private final Map<String, CacheEntry<Optional<RestaurantPayoutConfig>>> payoutCache = new ConcurrentHashMap<>();

    public RestaurantRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    private void evictRestaurantCaches() {
        allCache = null;
        idCache.clear();
        slugCache.clear();
        ownerCache.clear();
    }

    public Optional<Restaurant> findById(String restaurantId) {
        if (restaurantId == null || restaurantId.isBlank()) {
            return Optional.empty();
        }
        CacheEntry<Optional<Restaurant>> cached = idCache.get(restaurantId);
        if (cached != null && !cached.expired()) {
            return cached.value();
        }
        Optional<Restaurant> loaded = support.getById(COLLECTION, restaurantId, Restaurant.class);
        idCache.put(restaurantId, new CacheEntry<>(loaded, System.currentTimeMillis() + CACHE_TTL_MS));
        return loaded;
    }

    public Optional<Restaurant> findBySlug(String slug) {
        if (slug == null || slug.isBlank()) {
            return Optional.empty();
        }
        CacheEntry<Optional<Restaurant>> cached = slugCache.get(slug);
        if (cached != null && !cached.expired()) {
            return cached.value();
        }
        List<Restaurant> matches = support.getWhereEqual(COLLECTION, "slug", slug, Restaurant.class);
        Optional<Restaurant> found = matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(0));
        slugCache.put(slug, new CacheEntry<>(found, System.currentTimeMillis() + CACHE_TTL_MS));
        return found;
    }

    public List<Restaurant> findByOwnerUid(String ownerUid) {
        if (ownerUid == null || ownerUid.isBlank()) {
            return new ArrayList<>();
        }
        CacheEntry<List<Restaurant>> cached = ownerCache.get(ownerUid);
        if (cached != null && !cached.expired()) {
            return new ArrayList<>(cached.value());
        }
        List<Restaurant> loaded = support.getWhereEqual(COLLECTION, "ownerUid", ownerUid, Restaurant.class);
        ownerCache.put(ownerUid, new CacheEntry<>(List.copyOf(loaded), System.currentTimeMillis() + CACHE_TTL_MS));
        return loaded;
    }

    public List<Restaurant> findAll() {
        CacheEntry<List<Restaurant>> cached = allCache;
        if (cached != null && !cached.expired()) {
            return new ArrayList<>(cached.value());
        }
        List<Restaurant> loaded = support.getAll(COLLECTION, Restaurant.class);
        allCache = new CacheEntry<>(List.copyOf(loaded), System.currentTimeMillis() + CACHE_TTL_MS);
        return loaded;
    }

    public Restaurant save(Restaurant restaurant) {
        support.setDoc(COLLECTION, restaurant.getId(), restaurant);
        evictRestaurantCaches();
        return restaurant;
    }

    public void delete(String restaurantId) {
        support.deleteDoc(COLLECTION, restaurantId);
        evictRestaurantCaches();
        staffCache.keySet().removeIf(k -> k.startsWith(restaurantId + ":"));
    }

    public Optional<StaffMember> findStaff(String restaurantId, String staffUid) {
        String key = restaurantId + ":" + staffUid;
        CacheEntry<Optional<StaffMember>> cached = staffCache.get(key);
        if (cached != null && !cached.expired()) {
            return cached.value();
        }
        Optional<StaffMember> loaded = support.getSubDoc(COLLECTION, restaurantId, STAFF, staffUid, StaffMember.class);
        staffCache.put(key, new CacheEntry<>(loaded, System.currentTimeMillis() + CACHE_TTL_MS));
        return loaded;
    }

    public List<StaffMember> findAllStaff(String restaurantId) {
        return support.getSubCollection(COLLECTION, restaurantId, STAFF, StaffMember.class);
    }

    public StaffMember saveStaff(String restaurantId, StaffMember member) {
        support.setSubDoc(COLLECTION, restaurantId, STAFF, member.getUid(), member);
        staffCache.put(restaurantId + ":" + member.getUid(), new CacheEntry<>(Optional.of(member), System.currentTimeMillis() + CACHE_TTL_MS));
        return member;
    }

    public void deleteStaff(String restaurantId, String staffUid) {
        support.deleteSubDoc(COLLECTION, restaurantId, STAFF, staffUid);
        staffCache.remove(restaurantId + ":" + staffUid);
    }

    public Optional<RestaurantPayoutConfig> findPayoutConfig(String restaurantId) {
        if (restaurantId == null || restaurantId.isBlank()) {
            return Optional.empty();
        }
        CacheEntry<Optional<RestaurantPayoutConfig>> cached = payoutCache.get(restaurantId);
        if (cached != null && !cached.expired()) {
            return cached.value();
        }
        Optional<RestaurantPayoutConfig> loaded = support.getSubDoc(COLLECTION, restaurantId, PAYOUT_CONFIG, "default", RestaurantPayoutConfig.class);
        payoutCache.put(restaurantId, new CacheEntry<>(loaded, System.currentTimeMillis() + CACHE_TTL_MS));
        return loaded;
    }

    public RestaurantPayoutConfig savePayoutConfig(String restaurantId, RestaurantPayoutConfig config) {
        support.setSubDoc(COLLECTION, restaurantId, PAYOUT_CONFIG, "default", config);
        payoutCache.put(restaurantId, new CacheEntry<>(Optional.of(config), System.currentTimeMillis() + CACHE_TTL_MS));
        return config;
    }
}
