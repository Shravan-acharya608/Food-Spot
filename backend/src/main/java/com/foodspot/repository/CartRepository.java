package com.foodspot.repository;

import com.foodspot.model.Cart;
import com.foodspot.model.CartItem;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class CartRepository {

    public static final String COLLECTION = "carts";
    public static final String ITEMS = "items";

    private final FirestoreRepositorySupport support;

    public CartRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public Optional<Cart> findCartHeader(String uid) {
        return support.getById(COLLECTION, uid, Cart.class);
    }

    public Cart saveCartHeader(Cart cart) {
        Cart header = new Cart();
        header.setUid(cart.getUid());
        header.setRestaurantId(cart.getRestaurantId());
        header.setRestaurantName(cart.getRestaurantName());
        header.setUpdatedAt(cart.getUpdatedAt());
        support.setDoc(COLLECTION, cart.getUid(), header);
        return header;
    }

    public List<CartItem> findCartItems(String uid) {
        return support.getSubCollection(COLLECTION, uid, ITEMS, CartItem.class);
    }

    public Optional<CartItem> findCartItem(String uid, String itemId) {
        return support.getSubDoc(COLLECTION, uid, ITEMS, itemId, CartItem.class);
    }

    public CartItem saveCartItem(String uid, CartItem item) {
        support.setSubDoc(COLLECTION, uid, ITEMS, item.getId(), item);
        return item;
    }

    public void deleteCartItem(String uid, String itemId) {
        support.deleteSubDoc(COLLECTION, uid, ITEMS, itemId);
    }

    public void clearCart(String uid) {
        List<CartItem> items = findCartItems(uid);
        for (CartItem item : items) {
            deleteCartItem(uid, item.getId());
        }
        support.deleteDoc(COLLECTION, uid);
    }
}
