package com.foodspot.utility;

import com.foodspot.model.UserRole;

import java.util.ArrayList;
import java.util.List;

/**
 * Enforces the platform invariant that every FoodSpot account holds strictly
 * ONE exclusive role. Resolves any legacy multi-role profiles deterministically
 * by highest operational privilege.
 */
public final class UserRolePolicy {

    private static final List<UserRole> ROLE_PRIORITY = List.of(
            UserRole.PLATFORM_ADMIN,
            UserRole.RESTAURANT_OWNER,
            UserRole.RESTAURANT_MANAGER,
            UserRole.KITCHEN_STAFF,
            UserRole.DELIVERY_PARTNER,
            UserRole.CUSTOMER
    );

    private UserRolePolicy() {}

    public static UserRole resolvePrimary(List<UserRole> roles) {
        if (roles == null || roles.isEmpty()) {
            return UserRole.CUSTOMER;
        }
        for (UserRole candidate : ROLE_PRIORITY) {
            if (roles.contains(candidate)) {
                return candidate;
            }
        }
        return roles.get(0) != null ? roles.get(0) : UserRole.CUSTOMER;
    }

    public static List<UserRole> normalizeExclusive(List<UserRole> roles) {
        return new ArrayList<>(List.of(resolvePrimary(roles)));
    }

    public static boolean needsNormalization(List<UserRole> roles) {
        if (roles == null || roles.size() != 1) {
            return true;
        }
        return roles.get(0) != resolvePrimary(roles);
    }
}
