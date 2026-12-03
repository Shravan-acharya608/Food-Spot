package com.foodspot.repository;

import com.foodspot.model.UserAddress;
import com.foodspot.model.UserProfile;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class UserRepository {

    public static final String COLLECTION = "users";
    public static final String ADDRESSES = "addresses";

    private final FirestoreRepositorySupport support;

    public UserRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public Optional<UserProfile> findByUid(String uid) {
        return support.getById(COLLECTION, uid, UserProfile.class);
    }

    public UserProfile save(UserProfile user) {
        support.setDoc(COLLECTION, user.getUid(), user);
        return user;
    }

    public List<UserProfile> findAll() {
        return support.getAll(COLLECTION, UserProfile.class);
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
