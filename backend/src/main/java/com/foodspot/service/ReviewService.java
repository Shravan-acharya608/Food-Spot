package com.foodspot.service;

import com.foodspot.dto.ReviewCreateRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ConflictException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.Order;
import com.foodspot.model.OrderStatus;
import com.foodspot.model.Restaurant;
import com.foodspot.model.Review;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.repository.ReviewRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.utility.IdGenerator;
import com.foodspot.utility.MoneyUtils;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ReviewService {

    private final ReviewRepository reviewRepository;
    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;

    public ReviewService(
            ReviewRepository reviewRepository,
            OrderRepository orderRepository,
            RestaurantRepository restaurantRepository) {
        this.reviewRepository = reviewRepository;
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
    }

    public Review createReview(AuthenticatedUser user, ReviewCreateRequest req) {
        Order order = orderRepository.findById(req.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        if (!user.getUid().equals(order.getCustomerUid())) {
            throw new ForbiddenException("You can only review your own orders");
        }
        if (order.getStatus() != OrderStatus.COMPLETED && order.getStatus() != OrderStatus.DELIVERED) {
            throw new BadRequestException("REVIEW_INELIGIBLE", "Only completed or delivered orders can be reviewed");
        }
        if (reviewRepository.findByOrderId(order.getId()).isPresent()) {
            throw new ConflictException("DUPLICATE_REVIEW", "You have already reviewed this order");
        }

        Review review = new Review();
        review.setId(IdGenerator.shortId("rev"));
        review.setCustomerUid(user.getUid());
        review.setCustomerName(user.getFullName());
        review.setRestaurantId(order.getRestaurantId());
        review.setOrderId(order.getId());
        review.setRestaurantRating(req.getRestaurantRating());
        review.setFoodRating(req.getFoodRating());
        review.setReviewText(req.getReviewText().trim());
        review.setModerationStatus("PUBLISHED");
        review.setCreatedAt(System.currentTimeMillis());
        reviewRepository.save(review);

        recalculateRestaurantRating(order.getRestaurantId());
        return review;
    }

    public List<Review> listPublicForRestaurant(String restaurantId) {
        return reviewRepository.findByRestaurantId(restaurantId).stream()
                .filter(r -> "PUBLISHED".equals(r.getModerationStatus()))
                .toList();
    }

    public Review moderateReview(AuthenticatedUser admin, String reviewId, String status) {
        if (!admin.isAdmin()) {
            throw new ForbiddenException("Only platform administrators can moderate reviews");
        }
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Review not found"));
        review.setModerationStatus(status);
        reviewRepository.save(review);
        recalculateRestaurantRating(review.getRestaurantId());
        return review;
    }

    private void recalculateRestaurantRating(String restaurantId) {
        List<Review> published = listPublicForRestaurant(restaurantId);
        restaurantRepository.findById(restaurantId).ifPresent(r -> {
            if (published.isEmpty()) {
                r.setRating(0.0);
                r.setReviewCount(0);
            } else {
                double avg = published.stream()
                        .mapToDouble(rev -> (rev.getRestaurantRating() + rev.getFoodRating()) / 2.0)
                        .average()
                        .orElse(0.0);
                r.setRating(MoneyUtils.round(avg));
                r.setReviewCount(published.size());
            }
            r.setUpdatedAt(System.currentTimeMillis());
            restaurantRepository.save(r);
        });
    }
}
