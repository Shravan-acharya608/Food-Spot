package com.foodspot.service;

import com.foodspot.dto.StaffAssignRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ResourceNotFoundException;
import com.foodspot.model.StaffMember;
import com.foodspot.model.StaffPermission;
import com.foodspot.model.UserProfile;
import com.foodspot.model.UserRole;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.repository.UserRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class StaffService {

    private final RestaurantRepository restaurantRepository;
    private final UserRepository userRepository;
    private final PermissionGuard permissionGuard;
    private final AuditService auditService;
    private com.foodspot.repository.OrderRepository orderRepository;
    private com.foodspot.repository.CartRepository cartRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setRoleCheckRepositories(
            com.foodspot.repository.OrderRepository orderRepository,
            com.foodspot.repository.CartRepository cartRepository) {
        this.orderRepository = orderRepository;
        this.cartRepository = cartRepository;
    }

    public StaffService(
            RestaurantRepository restaurantRepository,
            UserRepository userRepository,
            PermissionGuard permissionGuard,
            AuditService auditService) {
        this.restaurantRepository = restaurantRepository;
        this.userRepository = userRepository;
        this.permissionGuard = permissionGuard;
        this.auditService = auditService;
    }

    public List<StaffMember> listStaff(AuthenticatedUser user, String restaurantId) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_STAFF);
        return restaurantRepository.findAllStaff(restaurantId);
    }

    public StaffMember assignStaff(AuthenticatedUser user, String restaurantId, StaffAssignRequest req) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_STAFF);
        if (req.getRole() != UserRole.RESTAURANT_MANAGER && req.getRole() != UserRole.KITCHEN_STAFF) {
            throw new BadRequestException("Staff role must be RESTAURANT_MANAGER or KITCHEN_STAFF");
        }

        UserProfile target = userRepository.findAll().stream()
                .filter(u -> u.getEmail() != null && u.getEmail().equalsIgnoreCase(req.getEmail().trim()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No registered FoodSpot user found with email " + req.getEmail()));

        java.util.List<UserRole> existingRoles = target.getRoles() != null ? target.getRoles() : java.util.List.of();
        for (UserRole existing : existingRoles) {
            if (existing != UserRole.CUSTOMER && existing != req.getRole()) {
                throw new com.foodspot.exception.ConflictException("ROLE_CONFLICT",
                        "This user already holds the role " + existing.name()
                                + ". One account can hold only one role — ask them to create a separate staff account.");
            }
        }
        if (target.getUid().equals(user.getUid()) || !restaurantRepository.findByOwnerUid(target.getUid()).isEmpty()) {
            throw new com.foodspot.exception.ConflictException("ROLE_CONFLICT",
                    "Restaurant owners already have full Kitchen access and cannot also be assigned a Kitchen/Manager Staff role.");
        }
        if (!existingRoles.contains(req.getRole())
                && orderRepository != null
                && !orderRepository.findByCustomerUid(target.getUid()).isEmpty()) {
            throw new com.foodspot.exception.ConflictException("CUSTOMER_HISTORY_CONFLICT",
                    "This user already has Customer order history. One account cannot be both a Customer and Kitchen Staff.");
        }

        StaffMember member = new StaffMember();
        member.setUid(target.getUid());
        member.setRestaurantId(restaurantId);
        member.setFullName(target.getFullName());
        member.setEmail(target.getEmail());
        member.setRole(req.getRole());
        // Do NOT auto-grant full owner permissions; use explicit permissions list (or minimal default for kitchen)
        List<StaffPermission> perms = req.getPermissions() != null
                ? req.getPermissions()
                : (req.getRole() == UserRole.KITCHEN_STAFF ? List.of(StaffPermission.MANAGE_KITCHEN) : List.of());
        member.setPermissions(perms);
        member.setActive(req.isActive());
        member.setAssignedAt(System.currentTimeMillis());
        restaurantRepository.saveStaff(restaurantId, member);

        if (!existingRoles.contains(req.getRole()) || existingRoles.size() != 1) {
            target.setRoles(new java.util.ArrayList<>(java.util.List.of(req.getRole())));
            target.setUpdatedAt(System.currentTimeMillis());
            userRepository.save(target);
            if (cartRepository != null) {
                cartRepository.clearCart(target.getUid());
            }
        }

        auditService.record(user.getUid(), user.getEmail(), "STAFF_ASSIGNED", "RESTAURANT", restaurantId,
                Map.of("staffUid", target.getUid(), "role", req.getRole().name()));
        return member;
    }

    public void removeStaff(AuthenticatedUser user, String restaurantId, String staffUid) {
        permissionGuard.requireRestaurantAccess(user, restaurantId, StaffPermission.MANAGE_STAFF);
        restaurantRepository.deleteStaff(restaurantId, staffUid);
        auditService.record(user.getUid(), user.getEmail(), "STAFF_REMOVED", "RESTAURANT", restaurantId,
                Map.of("staffUid", staffUid));
    }
}
