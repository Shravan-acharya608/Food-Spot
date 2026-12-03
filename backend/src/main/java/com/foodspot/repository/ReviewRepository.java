package com.foodspot.repository;

import com.foodspot.model.Review;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class ReviewRepository {

    public static final String COLLECTION = "reviews";

    private final FirestoreRepositorySupport support;

    public ReviewRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public Review save(Review review) {
        support.setDoc(COLLECTION, review.getId(), review);
        return review;
    }

    public Optional<Review> findById(String reviewId) {
        return support.getById(COLLECTION, reviewId, Review.class);
    }

    public List<Review> findByRestaurantId(String restaurantId) {
        List<Review> list = support.getWhereEqual(COLLECTION, "restaurantId", restaurantId, Review.class);
        list.sort(Comparator.comparingLong(Review::getCreatedAt).reversed());
        return list;
    }

    public Optional<Review> findByOrderId(String orderId) {
        List<Review> list = support.getWhereEqual(COLLECTION, "orderId", orderId, Review.class);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }
}
