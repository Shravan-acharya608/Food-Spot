package com.foodspot.controller;

import com.foodspot.dto.*;
import com.foodspot.model.AppNotification;
import com.foodspot.model.FavouriteItem;
import com.foodspot.model.Review;
import com.foodspot.model.SupportTicket;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.FavouriteService;
import com.foodspot.service.NotificationService;
import com.foodspot.service.ReviewService;
import com.foodspot.service.SupportService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class NotificationReviewSupportController {

    private final NotificationService notificationService;
    private final ReviewService reviewService;
    private final FavouriteService favouriteService;
    private final SupportService supportService;
    private final PermissionGuard permissionGuard;

    public NotificationReviewSupportController(
            NotificationService notificationService,
            ReviewService reviewService,
            FavouriteService favouriteService,
            SupportService supportService,
            PermissionGuard permissionGuard) {
        this.notificationService = notificationService;
        this.reviewService = reviewService;
        this.favouriteService = favouriteService;
        this.supportService = supportService;
        this.permissionGuard = permissionGuard;
    }

    @GetMapping("/api/me/notifications")
    public ApiResponse<List<AppNotification>> myNotifications() {
        return ApiResponse.ok(notificationService.listForUser(permissionGuard.currentUser().getUid()));
    }

    @PatchMapping("/api/me/notifications/{notificationId}/read")
    public ApiResponse<AppNotification> markRead(@PathVariable String notificationId) {
        return ApiResponse.ok("Marked read", notificationService.markRead(permissionGuard.currentUser().getUid(), notificationId));
    }

    @PostMapping("/api/me/notifications/read-all")
    public ApiResponse<Map<String, Integer>> markAllRead() {
        int count = notificationService.markAllRead(permissionGuard.currentUser().getUid());
        return ApiResponse.ok("All marked read", Map.of("updatedCount", count));
    }

    @GetMapping("/api/reviews/restaurant/{restaurantId}")
    public ApiResponse<List<Review>> restaurantReviews(@PathVariable String restaurantId) {
        return ApiResponse.ok(reviewService.listPublicForRestaurant(restaurantId));
    }

    @PostMapping("/api/reviews")
    public ApiResponse<Review> createReview(@Valid @RequestBody ReviewCreateRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Review published", reviewService.createReview(user, req));
    }

    @GetMapping("/api/me/favourites")
    public ApiResponse<List<FavouriteItem>> myFavourites() {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok(favouriteService.listFavourites(user.getUid()));
    }

    @PostMapping("/api/me/favourites")
    public ApiResponse<FavouriteItem> addFavourite(@Valid @RequestBody FavouriteRequest req) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        return ApiResponse.ok("Saved to favourites", favouriteService.addFavourite(user.getUid(), req));
    }

    @DeleteMapping("/api/me/favourites/{favId}")
    public ApiResponse<Void> removeFavourite(@PathVariable String favId) {
        AuthenticatedUser user = permissionGuard.currentUser();
        permissionGuard.requireCustomerOnly(user);
        favouriteService.removeFavourite(user.getUid(), favId);
        return ApiResponse.ok("Removed from favourites", null);
    }

    @PostMapping("/api/support/tickets")
    public ApiResponse<SupportTicket> createTicket(@Valid @RequestBody SupportTicketCreateRequest req) {
        return ApiResponse.ok("Support ticket created", supportService.createTicket(permissionGuard.currentUser(), req));
    }

    @GetMapping("/api/me/support/tickets")
    public ApiResponse<List<SupportTicket>> myTickets() {
        return ApiResponse.ok(supportService.listMyTickets(permissionGuard.currentUser().getUid()));
    }

    @GetMapping("/api/restaurant/support/tickets")
    public ApiResponse<List<SupportTicket>> restaurantTickets(@RequestParam String restaurantId) {
        return ApiResponse.ok(supportService.listRestaurantTickets(permissionGuard.currentUser(), restaurantId));
    }

    @PostMapping("/api/support/tickets/{ticketId}/reply")
    public ApiResponse<SupportTicket> replyTicket(
            @PathVariable String ticketId,
            @Valid @RequestBody SupportTicketReplyRequest req) {
        return ApiResponse.ok("Reply sent", supportService.replyToTicket(permissionGuard.currentUser(), ticketId, req));
    }
}
