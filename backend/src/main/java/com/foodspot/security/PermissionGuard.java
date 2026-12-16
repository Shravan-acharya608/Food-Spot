package com.foodspot.security;

import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.exception.UnauthorizedException;
import com.foodspot.model.Restaurant;
import com.foodspot.model.StaffMember;
import com.foodspot.model.StaffPermission;
import com.foodspot.model.UserRole;
import com.foodspot.repository.RestaurantRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class PermissionGuard {

    private final RestaurantRepository restaurantRepository;

    public PermissionGuard(RestaurantRepository restaurantRepository) {
        this.restaurantRepository = restaurantRepository;
    }

    public AuthenticatedUser currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthenticatedUser user)) {
            throw new UnauthorizedException("Authentication required");
        }
        return user;
    }

    public Optional<AuthenticatedUser> optionalCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
            return Optional.of(user);
        }
        return Optional.empty();
    }

    public void requireAdmin(AuthenticatedUser user) {
        if (!user.isAdmin()) {
            throw new ForbiddenException("Platform administrator access required");
        }
    }

    public boolean isPureCustomer(AuthenticatedUser user) {
        return user != null && user.isPureCustomer();
    }

    public void requireCustomerOnly(AuthenticatedUser user) {
        if (!isPureCustomer(user)) {
            throw new ForbiddenException(
                    "Owner, Kitchen Staff, and Admin accounts cannot act as Customer accounts. Use guest Table QR checkout or a separate Customer account.");
        }
    }

    public void requireDeliveryPartner(AuthenticatedUser user) {
        if (!user.hasRole(UserRole.DELIVERY_PARTNER) && !user.isAdmin()) {
            throw new ForbiddenException("Delivery partner access required");
        }
    }

    public Restaurant requireRestaurantAccess(AuthenticatedUser user, String restaurantId, StaffPermission requiredPermission) {
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));

        if (user.isAdmin()) {
            return restaurant;
        }
        if (user.getUid().equals(restaurant.getOwnerUid())) {
            return restaurant;
        }
        Optional<StaffMember> staffOpt = restaurantRepository.findStaff(restaurantId, user.getUid());
        if (staffOpt.isPresent()) {
            StaffMember staff = staffOpt.get();
            if (staff.isActive() && (requiredPermission == null || staff.getPermissions().contains(requiredPermission))) {
                return restaurant;
            }
        }
        throw new ForbiddenException("You do not have permission for this restaurant operation");
    }

    public boolean hasRestaurantAccess(AuthenticatedUser user, String restaurantId, StaffPermission requiredPermission) {
        if (user.isAdmin()) {
            return true;
        }
        Optional<Restaurant> restOpt = restaurantRepository.findById(restaurantId);
        if (restOpt.isPresent() && user.getUid().equals(restOpt.get().getOwnerUid())) {
            return true;
        }
        return restaurantRepository.findStaff(restaurantId, user.getUid())
                .filter(StaffMember::isActive)
                .map(staff -> requiredPermission == null || staff.getPermissions().contains(requiredPermission))
                .orElse(false);
    }
}
