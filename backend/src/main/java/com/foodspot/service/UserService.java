package com.foodspot.service;

import com.foodspot.dto.AddressRequest;
import com.foodspot.dto.ProfileUpdateRequest;
import com.foodspot.dto.RoleUpgradeRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ConflictException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.AccountStatus;
import com.foodspot.model.UserAddress;
import com.foodspot.model.UserProfile;
import com.foodspot.model.UserRole;
import com.foodspot.repository.CartRepository;
import com.foodspot.repository.OrderRepository;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.repository.UserRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.utility.IdGenerator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final RestaurantRepository restaurantRepository;
    private final AuditService auditService;
    private OrderRepository orderRepository;
    private CartRepository cartRepository;

    public UserService(UserRepository userRepository, RestaurantRepository restaurantRepository, AuditService auditService) {
        this.userRepository = userRepository;
        this.restaurantRepository = restaurantRepository;
        this.auditService = auditService;
    }

    @Autowired(required = false)
    public void setRoleCheckRepositories(OrderRepository orderRepository, CartRepository cartRepository) {
        this.orderRepository = orderRepository;
        this.cartRepository = cartRepository;
    }

    public Map<String, Object> getCurrentSessionSummary(AuthenticatedUser authUser) {
        UserProfile profile = userRepository.findByUid(authUser.getUid())
                .orElse(authUser.getProfile());
        List<UserAddress> addresses = userRepository.findAddresses(authUser.getUid());
        boolean missingPhone = profile.getPhone() == null || profile.getPhone().isBlank();
        boolean missingAddress = addresses.isEmpty();
        long customerOrdersCount = orderRepository != null
                ? orderRepository.findByCustomerUid(authUser.getUid()).size()
                : 0L;

        Map<String, Object> summary = new HashMap<>();
        summary.put("profile", profile);
        summary.put("addressesCount", addresses.size());
        summary.put("missingPhone", missingPhone);
        summary.put("missingAddress", missingAddress);
        summary.put("requiresProfileCompletion", missingPhone);
        summary.put("ownedRestaurantsCount", restaurantRepository.findByOwnerUid(authUser.getUid()).size());
        summary.put("customerOrdersCount", customerOrdersCount);
        summary.put("hasCustomerOrders", customerOrdersCount > 0);
        summary.put("primaryRole", (profile.getRoles() != null && !profile.getRoles().isEmpty())
                ? profile.getRoles().get(0) : UserRole.CUSTOMER);
        return summary;
    }

    public UserProfile getProfile(String uid) {
        return userRepository.findByUid(uid)
                .orElseThrow(() -> new ResourceNotFoundException("User profile not found"));
    }

    public UserProfile updateProfile(String uid, ProfileUpdateRequest req) {
        UserProfile profile = getProfile(uid);
        if (req.getFullName() != null && !req.getFullName().isBlank()) {
            profile.setFullName(req.getFullName().trim());
        }
        if (req.getPhone() != null) {
            String trimmed = req.getPhone().trim();
            if (!trimmed.equals(profile.getPhone())) {
                profile.setPhone(trimmed);
                // Never pretend phone is verified when OTP verification did not occur
                profile.setPhoneVerified(false);
            }
        }
        if (req.getProfileImageUrl() != null) {
            profile.setProfileImageUrl(req.getProfileImageUrl().trim());
        }
        if (req.getVehicleDetails() != null) {
            profile.setVehicleDetails(req.getVehicleDetails().trim());
        }
        if (req.getDeliveryAvailable() != null) {
            profile.setDeliveryAvailable(req.getDeliveryAvailable());
        }
        if (req.getNotificationPreferences() != null) {
            profile.setNotificationPreferences(req.getNotificationPreferences());
        }
        profile.setUpdatedAt(System.currentTimeMillis());
        return userRepository.save(profile);
    }

    public void registerFcmToken(String uid, String fcmToken) {
        if (fcmToken == null || fcmToken.isBlank()) {
            throw new BadRequestException("FCM token is required");
        }
        UserProfile profile = getProfile(uid);
        if (!profile.getFcmTokens().contains(fcmToken.trim())) {
            profile.getFcmTokens().add(fcmToken.trim());
            profile.setUpdatedAt(System.currentTimeMillis());
            userRepository.save(profile);
        }
    }

    public UserProfile deactivateSelf(String uid) {
        UserProfile profile = getProfile(uid);
        profile.setAccountStatus(AccountStatus.INACTIVE);
        profile.setUpdatedAt(System.currentTimeMillis());
        userRepository.save(profile);
        auditService.record(uid, profile.getEmail(), "SELF_DEACTIVATE", "USER", uid, null);
        return profile;
    }

    public UserProfile requestPartnerOnboarding(String uid, RoleUpgradeRequest req) {
        // Public users can NEVER self-assign PLATFORM_ADMIN, RESTAURANT_MANAGER, or KITCHEN_STAFF
        if (req.getRequestedRole() != UserRole.RESTAURANT_OWNER && req.getRequestedRole() != UserRole.DELIVERY_PARTNER) {
            throw new ForbiddenException("Only RESTAURANT_OWNER or DELIVERY_PARTNER onboarding can be requested");
        }
        UserProfile profile = getProfile(uid);
        List<UserRole> currentRoles = profile.getRoles() != null ? profile.getRoles() : List.of();
        for (UserRole existing : currentRoles) {
            if (existing != UserRole.CUSTOMER && existing != req.getRequestedRole()) {
                throw new ConflictException("ROLE_CONFLICT",
                        "This account is already registered as " + existing.name()
                                + ". One account can hold only one role — use a separate account.");
            }
        }
        if (currentRoles.contains(req.getRequestedRole()) && currentRoles.size() == 1) {
            return profile;
        }
        if (orderRepository != null && !orderRepository.findByCustomerUid(uid).isEmpty()) {
            throw new ConflictException("CUSTOMER_HISTORY_CONFLICT",
                    "This account already has Customer order history. One account cannot be both a Customer and a Restaurant Owner — please register a new account for your restaurant.");
        }
        profile.setRoles(new ArrayList<>(List.of(req.getRequestedRole())));
        if (cartRepository != null) {
            cartRepository.clearCart(uid);
        }
        if (req.getRequestedRole() == UserRole.DELIVERY_PARTNER && req.getVehicleDetails() != null) {
            profile.setVehicleDetails(req.getVehicleDetails().trim());
        }
        profile.setUpdatedAt(System.currentTimeMillis());
        userRepository.save(profile);
        auditService.record(uid, profile.getEmail(), "ROLE_ONBOARDING", "USER", uid,
                Map.of("role", req.getRequestedRole().name()));
        return profile;
    }

    public List<UserAddress> listAddresses(String uid) {
        return userRepository.findAddresses(uid);
    }

    public UserAddress addAddress(String uid, AddressRequest req) {
        List<UserAddress> existing = userRepository.findAddresses(uid);
        UserAddress address = new UserAddress();
        address.setId(IdGenerator.shortId("addr"));
        applyAddressFields(address, req);
        if (existing.isEmpty() || req.isDefault()) {
            clearDefaultFlag(uid, existing);
            address.setDefault(true);
        }
        return userRepository.saveAddress(uid, address);
    }

    public UserAddress updateAddress(String uid, String addressId, AddressRequest req) {
        UserAddress address = userRepository.findAddressById(uid, addressId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found"));
        applyAddressFields(address, req);
        if (req.isDefault()) {
            clearDefaultFlag(uid, userRepository.findAddresses(uid));
            address.setDefault(true);
        }
        return userRepository.saveAddress(uid, address);
    }

    public void deleteAddress(String uid, String addressId) {
        userRepository.findAddressById(uid, addressId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found"));
        userRepository.deleteAddress(uid, addressId);
    }

    private void applyAddressFields(UserAddress address, AddressRequest req) {
        address.setLabel(req.getLabel().trim());
        address.setFullName(req.getFullName().trim());
        address.setPhone(req.getPhone().trim());
        address.setAddressLine(req.getAddressLine().trim());
        address.setCity(req.getCity().trim());
        address.setState(req.getState().trim());
        address.setPostalCode(req.getPostalCode().trim());
        address.setLatitude(req.getLatitude());
        address.setLongitude(req.getLongitude());
    }

    private void clearDefaultFlag(String uid, List<UserAddress> existing) {
        for (UserAddress item : existing) {
            if (item.isDefault()) {
                item.setDefault(false);
                userRepository.saveAddress(uid, item);
            }
        }
    }
}
