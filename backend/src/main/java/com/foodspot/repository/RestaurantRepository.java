package com.foodspot.repository;

import com.foodspot.model.Restaurant;
import com.foodspot.model.StaffMember;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class RestaurantRepository {

    public static final String COLLECTION = "restaurants";
    public static final String STAFF = "staff";

    private final FirestoreRepositorySupport support;

    public RestaurantRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public Optional<Restaurant> findById(String restaurantId) {
        return support.getById(COLLECTION, restaurantId, Restaurant.class);
    }

    public Optional<Restaurant> findBySlug(String slug) {
        List<Restaurant> matches = support.getWhereEqual(COLLECTION, "slug", slug, Restaurant.class);
        return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(0));
    }

    public List<Restaurant> findByOwnerUid(String ownerUid) {
        return support.getWhereEqual(COLLECTION, "ownerUid", ownerUid, Restaurant.class);
    }

    public List<Restaurant> findAll() {
        return support.getAll(COLLECTION, Restaurant.class);
    }

    public Restaurant save(Restaurant restaurant) {
        support.setDoc(COLLECTION, restaurant.getId(), restaurant);
        return restaurant;
    }

    public Optional<StaffMember> findStaff(String restaurantId, String staffUid) {
        return support.getSubDoc(COLLECTION, restaurantId, STAFF, staffUid, StaffMember.class);
    }

    public List<StaffMember> findAllStaff(String restaurantId) {
        return support.getSubCollection(COLLECTION, restaurantId, STAFF, StaffMember.class);
    }

    public StaffMember saveStaff(String restaurantId, StaffMember member) {
        support.setSubDoc(COLLECTION, restaurantId, STAFF, member.getUid(), member);
        return member;
    }

    public void deleteStaff(String restaurantId, String staffUid) {
        support.deleteSubDoc(COLLECTION, restaurantId, STAFF, staffUid);
    }
}
