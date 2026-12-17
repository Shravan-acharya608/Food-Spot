package com.foodspot;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.AdminApprovalRequest;
import com.foodspot.dto.AdminPaymentModePasswordRequest;
import com.foodspot.dto.AdminPaymentModeToggleRequest;
import com.foodspot.dto.AdminUserStatusRequest;
import com.foodspot.dto.CartItemAddRequest;
import com.foodspot.dto.KitchenSettingsRequest;
import com.foodspot.dto.RestaurantRequest;
import com.foodspot.dto.RoleUpgradeRequest;
import com.foodspot.dto.StaffAssignRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ConflictException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.model.*;
import com.foodspot.qr.QrCodeGenerator;
import com.foodspot.repository.*;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminWorkflowAndSecurityTest {

    @Mock private UserRepository userRepository;
    @Mock private RestaurantRepository restaurantRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private PlatformConfigRepository platformConfigRepository;
    @Mock private MenuRepository menuRepository;
    @Mock private TableRepository tableRepository;
    @Mock private QrRepository qrRepository;
    @Mock private DineInSessionRepository sessionRepository;
    @Mock private CartRepository cartRepository;
    @Mock private NotificationService notificationService;
    @Mock private AuditService auditService;

    private AuthenticatedUser user(String uid, UserRole role) {
        UserProfile p = new UserProfile();
        p.setUid(uid);
        p.setFullName(uid);
        p.setEmail(uid + "@foodspot.test");
        p.setRoles(List.of(role));
        p.setAccountStatus(AccountStatus.ACTIVE);
        return new AuthenticatedUser(p, true);
    }

    @Test
    void adminApprovalLifecycleDeactivateReactivateControlledDeleteAndAnalytics() {
        PermissionGuard guard = new PermissionGuard(restaurantRepository);
        AdminService adminService = new AdminService(
                userRepository, restaurantRepository, orderRepository, paymentRepository,
                platformConfigRepository, notificationService, auditService, guard);
        adminService.setInspectionRepositories(menuRepository, tableRepository);

        AuthenticatedUser admin = user("adm_1", UserRole.PLATFORM_ADMIN);
        AuthenticatedUser nonAdmin = user("cust_1", UserRole.CUSTOMER);

        Restaurant pending = new Restaurant();
        pending.setId("rest_p1");
        pending.setName("Street Wok");
        pending.setOwnerUid("own_1");
        pending.setApprovalStatus(RestaurantApprovalStatus.PENDING_APPROVAL);
        pending.setActive(false);

        when(restaurantRepository.findById("rest_p1")).thenReturn(Optional.of(pending));
        when(restaurantRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findByUid("own_1")).thenReturn(Optional.of(user("own_1", UserRole.RESTAURANT_OWNER).getProfile()));
        when(menuRepository.findCategories("rest_p1")).thenReturn(List.of());
        when(menuRepository.findItems("rest_p1")).thenReturn(List.of());
        when(tableRepository.findByRestaurantId("rest_p1")).thenReturn(List.of());

        // Non-admin blocked cleanly
        assertThrows(ForbiddenException.class, () -> adminService.getRestaurantInspectionDetails(nonAdmin, "rest_p1"));

        // Inspect application + owner + menu
        Map<String, Object> detail = adminService.getRestaurantInspectionDetails(admin, "rest_p1");
        assertEquals(pending, detail.get("restaurant"));
        assertNotNull(detail.get("ownerProfile"));

        // Rejection without reason is blocked
        AdminApprovalRequest badReject = new AdminApprovalRequest();
        badReject.setApprovalStatus(RestaurantApprovalStatus.REJECTED);
        assertThrows(BadRequestException.class, () -> adminService.updateRestaurantApproval(admin, "rest_p1", badReject));

        // Approve pending application
        AdminApprovalRequest approveReq = new AdminApprovalRequest();
        approveReq.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        Restaurant approved = adminService.updateRestaurantApproval(admin, "rest_p1", approveReq);
        assertEquals(RestaurantApprovalStatus.APPROVED, approved.getApprovalStatus());
        assertTrue(approved.isActive());

        // Duplicate approval prevented cleanly
        assertThrows(ConflictException.class, () -> adminService.updateRestaurantApproval(admin, "rest_p1", approveReq));

        // Deactivate & reactivate without losing approval status
        Restaurant deactivated = adminService.setRestaurantActiveState(admin, "rest_p1", false, "Maintenance");
        assertFalse(deactivated.isActive());
        assertEquals(RestaurantApprovalStatus.APPROVED, deactivated.getApprovalStatus());
        Restaurant reactivated = adminService.setRestaurantActiveState(admin, "rest_p1", true, null);
        assertTrue(reactivated.isActive());

        // Controlled delete blocked while active paid orders exist
        Order livePaidOrder = new Order();
        livePaidOrder.setId("ord_live");
        livePaidOrder.setStatus(OrderStatus.PREPARING);
        livePaidOrder.setPaymentStatus(PaymentStatus.SUCCESS);
        when(orderRepository.findByRestaurantId("rest_p1")).thenReturn(List.of(livePaidOrder));
        assertThrows(ConflictException.class, () -> adminService.deleteRestaurantControlled(admin, "rest_p1", "Cleanup"));

        // Controlled delete succeeds once active orders are completed
        livePaidOrder.setStatus(OrderStatus.COMPLETED);
        adminService.deleteRestaurantControlled(admin, "rest_p1", "Closed by vendor");
        verify(restaurantRepository).delete("rest_p1");

        // Admin cannot suspend own account
        when(userRepository.findByUid("adm_1")).thenReturn(Optional.of(admin.getProfile()));
        AdminUserStatusRequest suspendSelf = new AdminUserStatusRequest();
        suspendSelf.setAccountStatus(AccountStatus.SUSPENDED);
        assertThrows(BadRequestException.class, () -> adminService.updateUserStatusOrRoles(admin, "adm_1", suspendSelf));

        // Analytics compute accurate separated counts excluding awaiting-payment drafts
        UserProfile ownerP = user("own_1", UserRole.RESTAURANT_OWNER).getProfile();
        UserProfile custP = user("cust_1", UserRole.CUSTOMER).getProfile();
        when(userRepository.findAll()).thenReturn(List.of(admin.getProfile(), ownerP, custP));
        when(restaurantRepository.findAll()).thenReturn(List.of(approved));
        Order draftUnpaid = new Order();
        draftUnpaid.setStatus(OrderStatus.AWAITING_PAYMENT);
        draftUnpaid.setPaymentStatus(PaymentStatus.PENDING);
        draftUnpaid.setTotal(999.0);
        when(orderRepository.findAll()).thenReturn(List.of(livePaidOrder, draftUnpaid));
        PaymentRecord verifiedPay = new PaymentRecord();
        verifiedPay.setStatus(PaymentStatus.SUCCESS);
        verifiedPay.setAmount(250.0);
        livePaidOrder.setTotal(250.0);
        when(paymentRepository.findAllPayments()).thenReturn(List.of(verifiedPay));

        Map<String, Object> kpis = adminService.getPlatformAnalytics(admin);
        assertEquals(1L, kpis.get("activeOwners"));
        assertEquals(1L, kpis.get("registeredCustomers"));
        assertEquals(0L, kpis.get("suspendedUsers"));
        assertEquals(1, kpis.get("totalOrders"));
        assertEquals(250.0, (double) kpis.get("grossMerchandiseValue"));

        // Suspending a customer records reason and excludes them from active customer count; deleting works only when safe
        when(userRepository.findByUid("cust_1")).thenReturn(Optional.of(custP));
        AdminUserStatusRequest suspendCust = new AdminUserStatusRequest();
        suspendCust.setAccountStatus(AccountStatus.SUSPENDED);
        suspendCust.setReason("Spam test account");
        UserProfile suspended = adminService.updateUserStatusOrRoles(admin, "cust_1", suspendCust);
        assertEquals(AccountStatus.SUSPENDED, suspended.getAccountStatus());
        assertEquals("Spam test account", suspended.getSuspensionReason());
        assertEquals(0L, adminService.getPlatformAnalytics(admin).get("registeredCustomers"));
        assertEquals(1L, adminService.getPlatformAnalytics(admin).get("suspendedUsers"));

        when(restaurantRepository.findByOwnerUid("cust_1")).thenReturn(List.of());
        when(orderRepository.findByCustomerUid("cust_1")).thenReturn(List.of());
        adminService.deleteUserControlled(admin, "cust_1", "Cleanup");
        verify(userRepository).deleteByUid("cust_1");
    }

    @Test
    void kitchenStaffIsStrictlyBlockedFromFinancialsQrMenuAndOwnerSettings() {
        PermissionGuard guard = new PermissionGuard(restaurantRepository);
        Restaurant rest = new Restaurant();
        rest.setId("rest_1");
        rest.setOwnerUid("owner_1");
        rest.setSlug("spice-hub");

        StaffMember cookStaff = new StaffMember();
        cookStaff.setUid("cook_1");
        cookStaff.setRole(UserRole.KITCHEN_STAFF);
        cookStaff.setActive(true);
        cookStaff.setPermissions(List.of(StaffPermission.MANAGE_KITCHEN));

        when(restaurantRepository.findById("rest_1")).thenReturn(Optional.of(rest));
        when(restaurantRepository.findStaff("rest_1", "cook_1")).thenReturn(Optional.of(cookStaff));

        AuthenticatedUser cook = user("cook_1", UserRole.KITCHEN_STAFF);

        PaymentService paymentService = new PaymentService(
                paymentRepository, orderRepository, notificationService, guard, auditService, new AppProperties());
        assertThrows(ForbiddenException.class, () -> paymentService.listRestaurantPayments(cook, "rest_1"));

        QrService qrService = new QrService(
                qrRepository, restaurantRepository, tableRepository, sessionRepository, guard, new QrCodeGenerator(), new AppProperties());
        assertThrows(ForbiddenException.class, () -> qrService.getRestaurantQr(cook, "rest_1"));

        RestaurantService restaurantService = new RestaurantService(restaurantRepository, menuRepository, userRepository, guard, auditService);
        MenuService menuService = new MenuService(menuRepository, restaurantService, guard);
        assertThrows(ForbiddenException.class, () -> menuService.getManageMenu(cook, "rest_1"));

        // Kitchen settings must require MANAGE_RESTAURANT_PROFILE (blocked for KITCHEN_STAFF)
        assertThrows(ForbiddenException.class, () -> guard.requireRestaurantAccess(cook, "rest_1", StaffPermission.MANAGE_RESTAURANT_PROFILE));
        assertDoesNotThrow(() -> guard.requireRestaurantAccess(cook, "rest_1", StaffPermission.MANAGE_KITCHEN));

        // Verify two distinct QR URLs cleanly map to public webpage vs Common Table QR ordering
        AppProperties qrProps = new AppProperties();
        qrProps.setFrontendPublicUrl("https://food-spot.web.app");
        QrService pubQrService = new QrService(
                qrRepository, restaurantRepository, tableRepository, sessionRepository, guard, new QrCodeGenerator(), qrProps);
        assertEquals("https://food-spot.web.app/restaurant-details.html?slug=spice-hub&source=google_qr",
                pubQrService.buildWebsiteGoogleUrl("spice-hub"));
        assertEquals("https://food-spot.web.app/public-order.html?slug=spice-hub&qr=tok_common",
                pubQrService.buildPublicRestaurantUrl("spice-hub", "tok_common", false));
    }

    @Test
    void enforcesExclusiveSingleRolePerAccountAndPreventsOwnerCustomerMix() {
        PermissionGuard guard = new PermissionGuard(restaurantRepository);
        AppProperties props = new AppProperties();

        // 1. Fresh user onboarding as RESTAURANT_OWNER replaces CUSTOMER cleanly (never keeps both roles)
        UserProfile freshOwnerCandidate = new UserProfile();
        freshOwnerCandidate.setUid("u_fresh_owner");
        freshOwnerCandidate.setEmail("freshowner@foodspot.test");
        freshOwnerCandidate.setRoles(new ArrayList<>(List.of(UserRole.CUSTOMER)));
        when(userRepository.findByUid("u_fresh_owner")).thenReturn(Optional.of(freshOwnerCandidate));
        when(orderRepository.findByCustomerUid("u_fresh_owner")).thenReturn(List.of());
        when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        UserService userService = new UserService(userRepository, restaurantRepository, auditService);
        userService.setRoleCheckRepositories(orderRepository, cartRepository);
        RoleUpgradeRequest ownerReq = new RoleUpgradeRequest();
        ownerReq.setRequestedRole(UserRole.RESTAURANT_OWNER);
        UserProfile upgraded = userService.requestPartnerOnboarding("u_fresh_owner", ownerReq);
        assertEquals(List.of(UserRole.RESTAURANT_OWNER), upgraded.getRoles());
        verify(cartRepository).clearCart("u_fresh_owner");

        // 2. Established Customer with prior order history CANNOT convert to RESTAURANT_OWNER
        UserProfile activeCust = new UserProfile();
        activeCust.setUid("u_est_cust");
        activeCust.setEmail("cust@foodspot.test");
        activeCust.setRoles(new ArrayList<>(List.of(UserRole.CUSTOMER)));
        Order pastOrder = new Order();
        pastOrder.setId("ord_past");
        when(userRepository.findByUid("u_est_cust")).thenReturn(Optional.of(activeCust));
        when(orderRepository.findByCustomerUid("u_est_cust")).thenReturn(List.of(pastOrder));

        assertThrows(ConflictException.class, () -> userService.requestPartnerOnboarding("u_est_cust", ownerReq));

        RestaurantService restaurantService = new RestaurantService(
                restaurantRepository, menuRepository, userRepository, guard, auditService);
        restaurantService.setRoleCheckRepositories(orderRepository, cartRepository);
        RestaurantRequest restReq = new RestaurantRequest();
        restReq.setName("Conflict Cafe");
        restReq.setVendorType(VendorType.STREET_FOOD_VENDOR);
        AuthenticatedUser estCustAuth = new AuthenticatedUser(activeCust, true);
        assertThrows(ConflictException.class, () -> restaurantService.registerRestaurant(estCustAuth, restReq));

        // 3. Kitchen Staff / Admin cannot register as Restaurant Owner on the same account
        AuthenticatedUser cookAuth = user("cook_x", UserRole.KITCHEN_STAFF);
        assertThrows(ConflictException.class, () -> restaurantService.registerRestaurant(cookAuth, restReq));

        // 4. Staff assignment enforces single exclusive role and rejects owners / active customers
        Restaurant rest = new Restaurant();
        rest.setId("rest_staff_check");
        rest.setOwnerUid("u_fresh_owner");
        when(restaurantRepository.findById("rest_staff_check")).thenReturn(Optional.of(rest));
        AuthenticatedUser realOwner = new AuthenticatedUser(upgraded, true);

        StaffService staffService = new StaffService(restaurantRepository, userRepository, guard, auditService);
        staffService.setRoleCheckRepositories(orderRepository, cartRepository);

        UserProfile freshCook = new UserProfile();
        freshCook.setUid("u_new_cook");
        freshCook.setEmail("newcook@foodspot.test");
        freshCook.setFullName("New Cook");
        freshCook.setRoles(new ArrayList<>(List.of(UserRole.CUSTOMER)));
        when(userRepository.findAll()).thenReturn(List.of(freshCook, upgraded, activeCust));
        when(restaurantRepository.findByOwnerUid("u_new_cook")).thenReturn(List.of());
        when(orderRepository.findByCustomerUid("u_new_cook")).thenReturn(List.of());

        StaffAssignRequest cookReq = new StaffAssignRequest();
        cookReq.setEmail("newcook@foodspot.test");
        cookReq.setRole(UserRole.KITCHEN_STAFF);
        staffService.assignStaff(realOwner, "rest_staff_check", cookReq);
        assertEquals(List.of(UserRole.KITCHEN_STAFF), freshCook.getRoles());

        StaffAssignRequest ownerAsCookReq = new StaffAssignRequest();
        ownerAsCookReq.setEmail("freshowner@foodspot.test");
        ownerAsCookReq.setRole(UserRole.KITCHEN_STAFF);
        assertThrows(ConflictException.class, () -> staffService.assignStaff(realOwner, "rest_staff_check", ownerAsCookReq));

        // 5. Admin cannot assign mixed roles to one user
        AdminService adminService = new AdminService(
                userRepository, restaurantRepository, orderRepository, paymentRepository,
                platformConfigRepository, notificationService, auditService, guard);
        AdminUserStatusRequest mixedRolesReq = new AdminUserStatusRequest();
        mixedRolesReq.setRoles(List.of(UserRole.CUSTOMER, UserRole.RESTAURANT_OWNER));
        assertThrows(BadRequestException.class,
                () -> adminService.updateUserStatusOrRoles(user("adm_1", UserRole.PLATFORM_ADMIN), "u_fresh_owner", mixedRolesReq));

        // 6. Owners, Kitchen Staff, Admins, and mixed accounts cannot act as Customer or add to Customer Cart
        assertThrows(ForbiddenException.class, () -> guard.requireCustomerOnly(realOwner));
        assertThrows(ForbiddenException.class, () -> guard.requireCustomerOnly(cookAuth));
        assertThrows(ForbiddenException.class, () -> guard.requireCustomerOnly(user("adm_1", UserRole.PLATFORM_ADMIN)));
        assertDoesNotThrow(() -> guard.requireCustomerOnly(user("pure_cust", UserRole.CUSTOMER)));

        CartService cartService = new CartService(cartRepository, menuRepository, restaurantService, props);
        cartService.setUserRepository(userRepository);
        CartItemAddRequest cartAdd = new CartItemAddRequest();
        cartAdd.setRestaurantId("rest_staff_check");
        cartAdd.setMenuItemId("item_1");
        cartAdd.setQuantity(1);
        assertThrows(ForbiddenException.class, () -> cartService.addItem("u_fresh_owner", cartAdd));

        // 7. Assigning an owner as staff rejects BEFORE saving StaffMember in repository
        assertThrows(ConflictException.class, () -> staffService.assignStaff(realOwner, "rest_staff_check", ownerAsCookReq));
        verify(restaurantRepository, never()).saveStaff(eq("rest_staff_check"), argThat(m -> "u_fresh_owner".equals(m.getUid())));

        // 8. Legacy multi-role arrays collapse deterministically to strictly ONE exclusive role
        assertEquals(List.of(UserRole.RESTAURANT_OWNER),
                com.foodspot.utility.UserRolePolicy.normalizeExclusive(List.of(UserRole.CUSTOMER, UserRole.RESTAURANT_OWNER)));
        assertEquals(List.of(UserRole.KITCHEN_STAFF),
                com.foodspot.utility.UserRolePolicy.normalizeExclusive(List.of(UserRole.CUSTOMER, UserRole.KITCHEN_STAFF)));
        assertEquals(List.of(UserRole.PLATFORM_ADMIN),
                com.foodspot.utility.UserRolePolicy.normalizeExclusive(List.of(UserRole.CUSTOMER, UserRole.RESTAURANT_OWNER, UserRole.PLATFORM_ADMIN)));
    }

    @Test
    void adminPasswordGatesPaymentModeToggleAndResistsSettingsBypass() {
        PermissionGuard guard = new PermissionGuard(restaurantRepository);
        AdminService adminService = new AdminService(
                userRepository, restaurantRepository, orderRepository, paymentRepository,
                platformConfigRepository, notificationService, auditService, guard);
        AppProperties props = new AppProperties();
        props.setRazorpayKeyId("rzp_live_123");
        props.setRazorpayKeySecret("rzp_secret_123");
        props.setRazorpayWebhookSecret("whsec_123");
        adminService.setAppProperties(props);

        PlatformSettings[] store = new PlatformSettings[1];
        when(platformConfigRepository.getSettings()).thenAnswer(inv -> Optional.ofNullable(store[0]));
        when(platformConfigRepository.saveSettings(any())).thenAnswer(inv -> {
            store[0] = inv.getArgument(0);
            return store[0];
        });

        AuthenticatedUser admin = user("adm_1", UserRole.PLATFORM_ADMIN);
        AuthenticatedUser nonAdmin = user("owner_1", UserRole.RESTAURANT_OWNER);

        // Non-admin strictly blocked
        assertThrows(ForbiddenException.class, () -> adminService.getPaymentModeStatus(nonAdmin));

        // Toggling before password is set fails
        AdminPaymentModeToggleRequest toggleOn = new AdminPaymentModeToggleRequest();
        toggleOn.setDemoPaymentsEnabled(true);
        toggleOn.setPassword("SecretPass#2026");
        assertThrows(BadRequestException.class, () -> adminService.togglePaymentMode(admin, toggleOn));

        // Weak password rejected
        AdminPaymentModePasswordRequest weakReq = new AdminPaymentModePasswordRequest();
        weakReq.setNewPassword("12345");
        assertThrows(BadRequestException.class, () -> adminService.setPaymentModePassword(admin, weakReq));

        // Set strong password -> BCrypt hashed (never stored plaintext), Demo remains OFF
        AdminPaymentModePasswordRequest pwdReq = new AdminPaymentModePasswordRequest();
        pwdReq.setNewPassword("SecretPass#2026");
        Map<String, Object> statusAfterPwd = adminService.setPaymentModePassword(admin, pwdReq);
        assertEquals(false, statusAfterPwd.get("demoPaymentsEnabled"));
        assertEquals("RAZORPAY", statusAfterPwd.get("effectiveProvider"));
        assertEquals(true, statusAfterPwd.get("paymentTogglePasswordConfigured"));
        assertNotNull(store[0].getPaymentTogglePasswordHash());
        assertNotEquals("SecretPass#2026", store[0].getPaymentTogglePasswordHash());

        // Wrong password rejected with 403
        AdminPaymentModeToggleRequest wrongPwdToggle = new AdminPaymentModeToggleRequest();
        wrongPwdToggle.setDemoPaymentsEnabled(true);
        wrongPwdToggle.setPassword("WrongPass999");
        assertThrows(ForbiddenException.class, () -> adminService.togglePaymentMode(admin, wrongPwdToggle));
        assertFalse(store[0].isDemoPaymentsEnabled());

        // Valid password enables Demo Testing Mode
        Map<String, Object> enabledStatus = adminService.togglePaymentMode(admin, toggleOn);
        assertEquals(true, enabledStatus.get("demoPaymentsEnabled"));
        assertEquals("DEMO_SANDBOX", enabledStatus.get("effectiveProvider"));

        // Generic saveSettings CANNOT alter payment mode or wipe password hash
        PlatformSettings tampered = new PlatformSettings();
        tampered.setTaxRatePercent(6.0);
        tampered.setDemoPaymentsEnabled(false);
        tampered.setPaymentTogglePasswordHash(null);
        adminService.saveSettings(admin, tampered);
        assertTrue(store[0].isDemoPaymentsEnabled());
        assertNotNull(store[0].getPaymentTogglePasswordHash());

        // Valid password returns gateway to Live Production Razorpay
        AdminPaymentModeToggleRequest toggleOff = new AdminPaymentModeToggleRequest();
        toggleOff.setDemoPaymentsEnabled(false);
        toggleOff.setPassword("SecretPass#2026");
        Map<String, Object> prodStatus = adminService.togglePaymentMode(admin, toggleOff);
        assertEquals(false, prodStatus.get("demoPaymentsEnabled"));
        assertEquals("RAZORPAY", prodStatus.get("effectiveProvider"));
    }
}
