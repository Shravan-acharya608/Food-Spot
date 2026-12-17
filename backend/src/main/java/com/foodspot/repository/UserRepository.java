package com.foodspot.repository;

import com.foodspot.model.UserAddress;
import com.foodspot.model.UserProfile;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class UserRepository {

    public static final String COLLECTION = "users";
    public static final String ADDRESSES = "addresses";
    private static final long CACHE_TTL_MS = 15_000L;

    private record CacheEntry<T>(T value, long expiresAt) {
        boolean expired() { return System.currentTimeMillis() > expiresAt; }
    }

    private final FirestoreRepositorySupport support;
    private final Map<String, CacheEntry<Optional<UserProfile>>> uidCache = new ConcurrentHashMap<>();

    public UserRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public Optional<UserProfile> findByUid(String uid) {
        if (uid == null || uid.isBlank()) {
            return Optional.empty();
        }
        CacheEntry<Optional<UserProfile>> cached = uidCache.get(uid);
        if (cached != null && !cached.expired()) {
            return cached.value();
        }
        Optional<UserProfile> loaded = support.getById(COLLECTION, uid, UserProfile.class);
        uidCache.put(uid, new CacheEntry<>(loaded, System.currentTimeMillis() + CACHE_TTL_MS));
        return loaded;
    }

    public UserProfile save(UserProfile user) {
        support.setDoc(COLLECTION, user.getUid(), user);
        uidCache.put(user.getUid(), new CacheEntry<>(Optional.of(user), System.currentTimeMillis() + CACHE_TTL_MS));
        return user;
    }

    public void deleteByUid(String uid) {
        if (uid == null || uid.isBlank()) {
            return;
        }
        support.deleteDoc(COLLECTION, uid);
        uidCache.remove(uid);
    }

    public List<UserProfile> findAll() {
        return support.getAll(COLLECTION, UserProfile.class);
    }

    public Optional<UserProfile> findByPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return Optional.empty();
        }
        String digits = phone.replaceAll("[^0-9]", "");
        return support.getAll(COLLECTION, UserProfile.class).stream()
                .filter(u -> u.getPhone() != null && !u.getPhone().isBlank())
                .filter(u -> {
                    String uDigits = u.getPhone().replaceAll("[^0-9]", "");
                    return uDigits.equals(digits) || (digits.length() >= 10 && uDigits.endsWith(digits.substring(digits.length() - 10)));
                })
                .findFirst();
    }

    public List<UserAddress> findAddresses(String uid) {
        return support.getSubCollection(COLLECTION, uid, ADDRESSES, UserAddress.class);
    }

    public Optional<UserAddress> findAddressById(String uid, String addressId) {
        return support.getSubDoc(COLLECTION, uid, ADDRESSES, addressId, UserAddress.class);
    }

    public UserAddress saveAddress(String uid, UserAddress address) {
        support.setSubDoc(COLLECTION, uid, ADDRESSES, address.getId(), address);
        return address;
    }

    public void deleteAddress(String uid, String addressId) {
        support.deleteSubDoc(COLLECTION, uid, ADDRESSES, addressId);
    }
}
