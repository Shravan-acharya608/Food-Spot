package com.foodspot;

import com.foodspot.config.AppProperties;
import com.foodspot.dto.OrderCreateRequest;
import com.foodspot.dto.PaymentVerifyRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.model.*;
import com.foodspot.repository.*;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.*;
import com.foodspot.utility.CryptoUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderAndPaymentServiceTest {

    @Mock private OrderRepository orderRepository;
    @Mock private CartRepository cartRepository;
    @Mock private MenuRepository menuRepository;
    @Mock private UserRepository userRepository;
    @Mock private RestaurantService restaurantService;
    @Mock private CouponService couponService;
    @Mock private QrService qrService;
    @Mock private InventoryService inventoryService;
    @Mock private DeliveryService deliveryService;
    @Mock private NotificationService notificationService;
    @Mock private PermissionGuard permissionGuard;
    @Mock private AuditService auditService;
    @Mock private PaymentRepository paymentRepository;

    @Test
    void orderCreationRecalculatesPricesTaxesAndTotalsFromFirestoreMenu() {
        AppProperties props = new AppProperties();
        props.setTaxRatePercent(5.0);
        CartService cartService = new CartService(cartRepository, menuRepository, restaurantService, props);
        OrderService orderService = new OrderService(
                orderRepository, cartRepository, menuRepository, userRepository,
                restaurantService, cartService, couponService, qrService,
                inventoryService, deliveryService, notificationService, permissionGuard, auditService, props);

        UserProfile profile = new UserProfile();
        profile.setUid("cust_1");
        profile.setFullName("Riya Sharma");
        profile.setEmail("riya@example.com");
        profile.setPhone("+919999999999");
        profile.setRoles(List.of(UserRole.CUSTOMER));
        AuthenticatedUser authUser = new AuthenticatedUser(profile, true);

        Cart header = new Cart();
        header.setUid("cust_1");
        header.setRestaurantId("rest_1");

        CartItem ci = new CartItem();
        ci.setId("ci_1");
        ci.setMenuItemId("item_1");
        ci.setMenuItemName("Masala Dosa");
        ci.setQuantity(2);

        Restaurant rest = new Restaurant();
        rest.setId("rest_1");
        rest.setOwnerUid("owner_1");
        rest.setName("South Spice");
        rest.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        rest.setActive(true);
        rest.getDeliverySettings().setMinimumOrder(100.0);
        rest.getDeliverySettings().setDeliveryFee(30.0);
        rest.getDeliverySettings().setPackagingFee(10.0);

        MenuItem liveItem = new MenuItem();
        liveItem.setId("item_1");
        liveItem.setName("Masala Dosa");
        liveItem.setPrice(120.0);
        liveItem.setFoodType(FoodType.VEG);
        liveItem.setAvailability(MenuItemAvailability.AVAILABLE);

        UserAddress addr = new UserAddress();
        addr.setId("addr_1");
        addr.setAddressLine("12 Park Street");
        addr.setCity("Bengaluru");

        when(cartRepository.findCartHeader("cust_1")).thenReturn(Optional.of(header));
        when(cartRepository.findCartItems("cust_1")).thenReturn(List.of(ci));
        when(restaurantService.getPublicById("rest_1")).thenReturn(rest);
        when(restaurantService.isAcceptingOrdersNow(rest)).thenReturn(true);
        when(menuRepository.findItemById("rest_1", "item_1")).thenReturn(Optional.of(liveItem));
        when(couponService.validateAndComputeDiscount("rest_1", null, "cust_1", 240.0))
                .thenReturn(new CouponService.CouponValidationResult(null, 0.0));
        when(userRepository.findAddressById("cust_1", "addr_1")).thenReturn(Optional.of(addr));

        OrderCreateRequest req = new OrderCreateRequest();
        req.setOrderType(OrderType.DELIVERY);
        req.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY);
        req.setAddressId("addr_1");

        Order created = orderService.placeOrder(authUser, req);
        // 2 * 120 = 240 subtotal + 5% tax (12) + 30 delivery + 10 packaging = 292
        assertEquals(240.0, created.getSubtotal());
        assertEquals(12.0, created.getTax());
        assertEquals(292.0, created.getTotal());
        assertEquals(OrderStatus.PLACED, created.getStatus());
        verify(cartRepository).clearCart("cust_1");
    }

    @Test
    void orderStatusTransitionsEnforceStateMachine() {
        assertTrue(OrderStatus.PLACED.canTransitionTo(OrderStatus.CONFIRMED));
        assertFalse(OrderStatus.PLACED.canTransitionTo(OrderStatus.DELIVERED));
        assertFalse(OrderStatus.COMPLETED.canTransitionTo(OrderStatus.CANCELLED));
    }

    @Test
    void razorpaySignatureVerificationAndIdempotencyWorkCorrectly() {
        AppProperties props = new AppProperties();
        props.setRazorpayKeyId("rzp_test_123");
        props.setRazorpayKeySecret("super_secret_key");

        PaymentService paymentService = new PaymentService(
                paymentRepository, orderRepository, notificationService, permissionGuard, auditService, props);

        UserProfile p = new UserProfile();
        p.setUid("cust_1");
        p.setRoles(List.of(UserRole.CUSTOMER));
        AuthenticatedUser user = new AuthenticatedUser(p, true);

        PaymentRecord rec = new PaymentRecord();
        rec.setId("pay_1");
        rec.setOrderId("ord_1");
        rec.setCustomerUid("cust_1");
        rec.setRestaurantId("rest_1");
        rec.setGateway("RAZORPAY");
        rec.setGatewayOrderId("order_rzp_abc");
        rec.setAmount(250.0);
        rec.setStatus(PaymentStatus.INITIATED);

        Order ord = new Order();
        ord.setId("ord_1");
        ord.setOrderNumber("FS-100");
        ord.setCustomerUid("cust_1");

        when(paymentRepository.findPaymentById("pay_1")).thenReturn(Optional.of(rec));
        when(orderRepository.findById("ord_1")).thenReturn(Optional.of(ord));

        String validSig = CryptoUtils.hmacSha256Hex("super_secret_key", "order_rzp_abc|pay_xyz");
        PaymentVerifyRequest req = new PaymentVerifyRequest();
        req.setPaymentId("pay_1");
        req.setGatewayOrderId("order_rzp_abc");
        req.setGatewayPaymentId("pay_xyz");
        req.setGatewaySignature(validSig);

        PaymentRecord verified = paymentService.verifyPayment(user, req);
        assertEquals(PaymentStatus.SUCCESS, verified.getStatus());

        // Duplicate verification is idempotent and does not re-fail or re-save
        PaymentRecord idempotent = paymentService.verifyPayment(user, req);
        assertEquals(PaymentStatus.SUCCESS, idempotent.getStatus());
        verify(paymentRepository, times(1)).savePayment(any());
    }
}
