package com.foodspot;

import com.foodspot.exception.ForbiddenException;
import com.foodspot.model.*;
import com.foodspot.repository.RestaurantRepository;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PermissionGuardAndAuthTest {

    @Mock
    private RestaurantRepository restaurantRepository;

    @InjectMocks
    private PermissionGuard guard;

    private AuthenticatedUser userWithRole(String uid, UserRole role) {
        UserProfile p = new UserProfile();
        p.setUid(uid);
        p.setEmail(uid + "@foodspot.test");
        p.setRoles(List.of(role));
        p.setAccountStatus(AccountStatus.ACTIVE);
        return new AuthenticatedUser(p, true);
    }

    @Test
    void ownerCanAccessOwnRestaurantButNotOthers() {
        Restaurant r = new Restaurant();
        r.setId("rest_1");
        r.setOwnerUid("owner_1");
        when(restaurantRepository.findById("rest_1")).thenReturn(Optional.of(r));
        when(restaurantRepository.findStaff("rest_1", "owner_2")).thenReturn(Optional.empty());

        AuthenticatedUser owner1 = userWithRole("owner_1", UserRole.RESTAURANT_OWNER);
        AuthenticatedUser owner2 = userWithRole("owner_2", UserRole.RESTAURANT_OWNER);

        assertEquals("rest_1", guard.requireRestaurantAccess(owner1, "rest_1", StaffPermission.MANAGE_MENU).getId());
        assertThrows(ForbiddenException.class,
                () -> guard.requireRestaurantAccess(owner2, "rest_1", StaffPermission.MANAGE_MENU));
    }

    @Test
    void managerGetsOnlyExplicitlyAssignedPermissions() {
        Restaurant r = new Restaurant();
        r.setId("rest_1");
        r.setOwnerUid("owner_1");

        StaffMember mgr = new StaffMember();
        mgr.setUid("mgr_1");
        mgr.setRole(UserRole.RESTAURANT_MANAGER);
        mgr.setActive(true);
        mgr.setPermissions(List.of(StaffPermission.MANAGE_ORDERS));

        when(restaurantRepository.findById("rest_1")).thenReturn(Optional.of(r));
        when(restaurantRepository.findStaff("rest_1", "mgr_1")).thenReturn(Optional.of(mgr));

        AuthenticatedUser manager = userWithRole("mgr_1", UserRole.RESTAURANT_MANAGER);
        assertDoesNotThrow(() -> guard.requireRestaurantAccess(manager, "rest_1", StaffPermission.MANAGE_ORDERS));
        assertThrows(ForbiddenException.class,
                () -> guard.requireRestaurantAccess(manager, "rest_1", StaffPermission.MANAGE_STAFF));
    }

    @Test
    void nonAdminCannotCallAdminGuard() {
        AuthenticatedUser customer = userWithRole("cust_1", UserRole.CUSTOMER);
        assertThrows(ForbiddenException.class, () -> guard.requireAdmin(customer));
    }

    @Test
    void deliveryGuardBlocksCustomer() {
        AuthenticatedUser customer = userWithRole("cust_1", UserRole.CUSTOMER);
        assertThrows(ForbiddenException.class, () -> guard.requireDeliveryPartner(customer));
    }
}
