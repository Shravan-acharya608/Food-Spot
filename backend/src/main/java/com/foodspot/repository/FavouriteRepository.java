package com.foodspot.repository;

import com.foodspot.model.FavouriteItem;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class FavouriteRepository {

    public static final String COLLECTION = "favourites";
    public static final String ITEMS = "items";

    private final FirestoreRepositorySupport support;

    public FavouriteRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public List<FavouriteItem> findByUid(String uid) {
        return support.getSubCollection(COLLECTION, uid, ITEMS, FavouriteItem.class);
    }

    public FavouriteItem save(String uid, FavouriteItem item) {
        support.setSubDoc(COLLECTION, uid, ITEMS, item.getId(), item);
        return item;
    }

    public void delete(String uid, String favId) {
        support.deleteSubDoc(COLLECTION, uid, ITEMS, favId);
    }
}
