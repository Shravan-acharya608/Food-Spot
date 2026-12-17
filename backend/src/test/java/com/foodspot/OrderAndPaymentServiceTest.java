package com.foodspot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodspot.config.AppProperties;
import com.foodspot.dto.GuestTableOrderRequest;
import com.foodspot.dto.OrderArrivalRequest;
import com.foodspot.dto.OrderCreateRequest;
import com.foodspot.dto.PaymentCreateRequest;
import com.foodspot.dto.PaymentVerifyRequest;
import com.foodspot.dto.PayoutSetupRequest;
import com.foodspot.dto.ReservationStatusRequest;
import com.foodspot.dto.UpiLookupRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.model.*;
import com.foodspot.repository.*;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.*;
import com.foodspot.utility.CryptoUtils;
import com.foodspot.utility.PaymentModePolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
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
    @Mock private PreparationSchedulerService preparationSchedulerService;
    @Mock private KitchenAssistantService kitchenAssistantService;
    @Mock private ReservationRepository reservationRepository;
    @Mock private PreparationScheduleRepository scheduleRepository;
    @Mock private TableRepository tableRepository;
    @Mock private RestaurantRepository restaurantRepository;

    private AuthenticatedUser makeCustomer(String uid) {
        UserProfile profile = new UserProfile();
        profile.setUid(uid);
        profile.setFullName("Riya Sharma");
        profile.setEmail(uid + "@example.com");
        profile.setPhone("+919999999999");
        profile.setRoles(List.of(UserRole.CUSTOMER));
        return new AuthenticatedUser(profile, true);
    }

    @Test
    void orderStartsAwaitingPaymentAndEntersKitchenScheduleOnlyAfterVerifiedGatewayPayment() {
        AppProperties props = new AppProperties();
        props.setTaxRatePercent(5.0);
        props.setRazorpayKeyId("rzp_test_123");
        props.setRazorpayKeySecret("super_secret_key");

        CartService cartService = new CartService(cartRepository, menuRepository, restaurantService, props);
        OrderService orderService = new OrderService(
                orderRepository, cartRepository, menuRepository, userRepository,
                restaurantService, cartService, couponService, qrService,
                inventoryService, deliveryService, notificationService, permissionGuard, auditService, props,
                preparationSchedulerService, kitchenAssistantService, reservationRepository, scheduleRepository);

        PaymentService paymentService = new PaymentService(
                paymentRepository, orderRepository, notificationService, permissionGuard, auditService, props);
        paymentService.setVendorAlertDependencies(restaurantRepository, kitchenAssistantService);
        paymentService.setOrderService(orderService);
        RazorpayGatewayClient rzpClient = mock(RazorpayGatewayClient.class);
        paymentService.setRazorpayGatewayClient(rzpClient);

        AuthenticatedUser authUser = makeCustomer("cust_1");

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
        when(restaurantService.getPublicByIdOptional("rest_1")).thenReturn(Optional.of(rest));
        when(restaurantService.isAcceptingOrdersNow(rest)).thenReturn(true);
        when(menuRepository.findItemById("rest_1", "item_1")).thenReturn(Optional.of(liveItem));
        when(couponService.validateAndComputeDiscount("rest_1", null, "cust_1", 240.0))
                .thenReturn(new CouponService.CouponValidationResult(null, 0.0));
        when(userRepository.findAddressById("cust_1", "addr_1")).thenReturn(Optional.of(addr));
        when(preparationSchedulerService.scheduleOrder(any(), any(), anyLong())).thenAnswer(inv -> new PreparationSchedule());

        OrderCreateRequest req = new OrderCreateRequest();
        req.setOrderType(OrderType.DELIVERY);
        req.setPaymentMethod(PaymentMethod.ONLINE_RAZORPAY);
        req.setAddressId("addr_1");

        // 2 * 120 = 240 subtotal + 5% tax (12) + 30 delivery + 10 packaging = 292
        Order created = orderService.placeOrder(authUser, req);
        assertEquals(240.0, created.getSubtotal());
        assertEquals(12.0, created.getTax());
        assertEquals(292.0, created.getTotal());
        assertEquals(OrderStatus.AWAITING_PAYMENT, created.getStatus());
        assertEquals(PaymentStatus.PENDING, created.getPaymentStatus());

        // CRITICAL: Pre-payment order has NOT cleared cart, entered PreparationSchedule, or notified kitchen!
        verify(cartRepository, never()).clearCart("cust_1");
        verify(preparationSchedulerService, never()).scheduleOrder(any(), any(), anyLong());
        verify(kitchenAssistantService, never()).announceNewOrder(any(), any());

        when(orderRepository.findById(created.getId())).thenReturn(Optional.of(created));
        when(paymentRepository.findPaymentByOrderId(created.getId())).thenReturn(Optional.empty());
        when(paymentRepository.savePayment(any())).thenAnswer(inv -> inv.getArgument(0));
        when(rzpClient.createOrder(created.getOrderNumber(), created.getId(), "rest_1", 292.0))
                .thenReturn("order_rzp_live_1");

        PaymentCreateRequest payReq = new PaymentCreateRequest();
        payReq.setOrderId(created.getId());
        payReq.setPaymentMethod(PaymentMethod.ONLINE_RAZORPAY);
        Map<String, Object> intent = paymentService.createPaymentIntent(authUser, payReq);
        PaymentRecord rec = (PaymentRecord) intent.get("payment");
        when(paymentRepository.findPaymentById(rec.getId())).thenReturn(Optional.of(rec));

        // Complete verified Razorpay HMAC payment -> transitions AWAITING_PAYMENT -> PLACED, schedules, clears cart & notifies kitchen
        String validSig = CryptoUtils.hmacSha256Hex("super_secret_key", "order_rzp_live_1|pay_rzp_777");
        PaymentVerifyRequest verifyReq = new PaymentVerifyRequest();
        verifyReq.setPaymentId(rec.getId());
        verifyReq.setGatewayOrderId("order_rzp_live_1");
        verifyReq.setGatewayPaymentId("pay_rzp_777");
        verifyReq.setGatewaySignature(validSig);

        PaymentRecord verified = paymentService.verifyPayment(authUser, verifyReq);
        assertEquals(PaymentStatus.SUCCESS, verified.getStatus());
        assertEquals(OrderStatus.PLACED, created.getStatus());
        verify(cartRepository).clearCart("cust_1");
        verify(preparationSchedulerService).scheduleOrder(any(), eq(created), anyLong());
        verify(kitchenAssistantService).announceNewOrder(created, rest);
    }

    @Test
    void rejectsUnpaidBypassesInvalidSignaturesAndTamperedWebhookAmounts() {
        AppProperties props = new AppProperties();
        props.setRazorpayKeyId("rzp_live_abc");
        props.setRazorpayKeySecret("rzp_secret_xyz");
        props.setRazorpayWebhookSecret("whsec_live_123");
        // Production defaults: demoPaymentEnabled == false
        assertFalse(props.isDemoPaymentEnabled());

        CartService cartService = new CartService(cartRepository, menuRepository, restaurantService, props);
        OrderService orderService = new OrderService(
                orderRepository, cartRepository, menuRepository, userRepository,
                restaurantService, cartService, couponService, qrService,
                inventoryService, deliveryService, notificationService, permissionGuard, auditService, props,
                preparationSchedulerService, kitchenAssistantService, reservationRepository, scheduleRepository);

        PaymentService paymentService = new PaymentService(
                paymentRepository, orderRepository, notificationService, permissionGuard, auditService, props);
        paymentService.setOrderService(orderService);

        AuthenticatedUser cust = makeCustomer("cust_1");

        Cart header = new Cart();
        header.setUid("cust_1");
        header.setRestaurantId("rest_1");
        CartItem ci = new CartItem();
        ci.setId("ci_1");
        ci.setMenuItemId("item_1");
        ci.setQuantity(1);
        Restaurant rest = new Restaurant();
        rest.setId("rest_1");
        rest.setOwnerUid("owner_1");
        rest.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        rest.setActive(true);
        when(cartRepository.findCartHeader("cust_1")).thenReturn(Optional.of(header));
        when(cartRepository.findCartItems("cust_1")).thenReturn(List.of(ci));
        when(restaurantService.getPublicById("rest_1")).thenReturn(rest);
        when(restaurantService.isAcceptingOrdersNow(rest)).thenReturn(true);

        // 1. Disallowed payment methods MUST be rejected immediately
        for (PaymentMethod disallowed : List.of(
                PaymentMethod.PAY_ON_ARRIVAL,
                PaymentMethod.CASH_AT_RESTAURANT,
                PaymentMethod.CASH_ON_DELIVERY,
                PaymentMethod.ONLINE_UPI_GPAY,
                PaymentMethod.ONLINE_UPI_PHONEPE,
                PaymentMethod.ONLINE_UPI_PAYTM,
                PaymentMethod.DEMO_SANDBOX)) {
            OrderCreateRequest badReq = new OrderCreateRequest();
            badReq.setOrderType(OrderType.TAKEAWAY);
            badReq.setPaymentMethod(disallowed);
            assertThrows(BadRequestException.class, () -> orderService.placeOrder(cust, badReq),
                    "Method " + disallowed + " should be blocked by mandatory online payment enforcement");
        }

        // 2. Tampered signature keeps order in AWAITING_PAYMENT
        Order ord = new Order();
        ord.setId("ord_tamper");
        ord.setOrderNumber("FS-TMP-1");
        ord.setCustomerUid("cust_1");
        ord.setRestaurantId("rest_1");
        ord.setTotal(450.0);
        ord.setStatus(OrderStatus.AWAITING_PAYMENT);
        ord.setPaymentMethod(PaymentMethod.ONLINE_RAZORPAY);
        ord.setPaymentStatus(PaymentStatus.INITIATED);

        PaymentRecord rec = new PaymentRecord();
        rec.setId("pay_tmp");
        rec.setOrderId("ord_tamper");
        rec.setCustomerUid("cust_1");
        rec.setRestaurantId("rest_1");
        rec.setGateway("RAZORPAY");
        rec.setGatewayOrderId("order_rzp_real");
        rec.setAmount(450.0);
        rec.setStatus(PaymentStatus.INITIATED);

        when(paymentRepository.findPaymentById("pay_tmp")).thenReturn(Optional.of(rec));
        when(orderRepository.findById("ord_tamper")).thenReturn(Optional.of(ord));

        PaymentVerifyRequest badSig = new PaymentVerifyRequest();
        badSig.setPaymentId("pay_tmp");
        badSig.setGatewayOrderId("order_rzp_real");
        badSig.setGatewayPaymentId("pay_fake");
        badSig.setGatewaySignature("0000deadbeef");
        PaymentRecord failedRec = paymentService.verifyPayment(cust, badSig);
        assertEquals(PaymentStatus.FAILED, failedRec.getStatus());
        assertEquals(OrderStatus.AWAITING_PAYMENT, ord.getStatus());

        // 3. Unpaid order CANNOT claim a table at arrival
        assertThrows(BadRequestException.class,
                () -> orderService.confirmArrivalAndAssignTable(cust, "ord_tamper", new OrderArrivalRequest()));

        // 4. Webhook with forged/smaller amount (e.g. 100 paise instead of 45000 paise) is rejected
        rec.setStatus(PaymentStatus.INITIATED);
        when(paymentRepository.findPaymentByGatewayOrderId("order_rzp_real")).thenReturn(Optional.of(rec));
        String underpaidRaw = "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_1\",\"order_id\":\"order_rzp_real\",\"amount\":100,\"currency\":\"INR\"}}}}";
        String underpaidSig = CryptoUtils.hmacSha256Hex("whsec_live_123", underpaidRaw);
        Map<String, Object> underpaidMap = Map.of(
                "event", "payment.captured",
                "payload", Map.of("payment", Map.of("entity", Map.of("id", "pay_1", "order_id", "order_rzp_real", "amount", 100, "currency", "INR")))
        );
        assertThrows(BadRequestException.class, () -> paymentService.processWebhook(underpaidRaw, underpaidSig, underpaidMap));

        // 5. Invalid webhook signature is rejected with 403 Forbidden
        assertThrows(ForbiddenException.class, () -> paymentService.processWebhook(underpaidRaw, "bad_hmac", underpaidMap));
    }

    @Test
    void advanceOrderSchedulesOnPaymentConfirmLinksTableOnArrivalAndRejectsOutOfHours() {
        AppProperties props = new AppProperties();
        props.setTaxRatePercent(5.0);
        props.setDemoPaymentEnabled(true);
        CartService cartService = new CartService(cartRepository, menuRepository, restaurantService, props);
        OrderService orderService = new OrderService(
                orderRepository, cartRepository, menuRepository, userRepository,
                restaurantService, cartService, couponService, qrService,
                inventoryService, deliveryService, notificationService, permissionGuard, auditService, props,
                preparationSchedulerService, kitchenAssistantService, reservationRepository, scheduleRepository);
        PaymentService paymentService = new PaymentService(
                paymentRepository, orderRepository, notificationService, permissionGuard, auditService, props);
        paymentService.setVendorAlertDependencies(restaurantRepository, kitchenAssistantService);
        paymentService.setOrderService(orderService);

        AuthenticatedUser user = makeCustomer("cust_1");

        Cart header = new Cart();
        header.setUid("cust_1");
        header.setRestaurantId("rest_1");
        CartItem ci = new CartItem();
        ci.setId("ci_1");
        ci.setMenuItemId("item_biryani");
        ci.setMenuItemName("Chicken Biryani");
        ci.setQuantity(1);

        Restaurant rest = new Restaurant();
        rest.setId("rest_1");
        rest.setOwnerUid("owner_1");
        rest.setName("Spice Spot");
        rest.setTimezone("Asia/Kolkata");
        rest.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        rest.setActive(true);

        MenuItem biryani = new MenuItem();
        biryani.setId("item_biryani");
        biryani.setName("Chicken Biryani");
        biryani.setPrice(280.0);
        biryani.setPreparationTimeMinutes(30);
        biryani.setFoodType(FoodType.NON_VEG);
        biryani.setAvailability(MenuItemAvailability.AVAILABLE);

        long futureArrival = System.currentTimeMillis() + 90 * 60_000L;
        when(cartRepository.findCartHeader("cust_1")).thenReturn(Optional.of(header));
        when(cartRepository.findCartItems("cust_1")).thenReturn(List.of(ci));
        when(restaurantService.getPublicById("rest_1")).thenReturn(rest);
        when(restaurantService.getPublicByIdOptional("rest_1")).thenReturn(Optional.of(rest));
        when(restaurantService.isAcceptingOrdersNow(rest)).thenReturn(true);
        when(restaurantService.resolveZone(rest)).thenReturn(ZoneId.of("Asia/Kolkata"));
        when(menuRepository.findItemById("rest_1", "item_biryani")).thenReturn(Optional.of(biryani));
        when(couponService.validateAndComputeDiscount("rest_1", null, "cust_1", 280.0))
                .thenReturn(new CouponService.CouponValidationResult(null, 0.0));
        when(preparationSchedulerService.scheduleOrder(any(), any(), anyLong())).thenAnswer(inv -> {
            Order o = inv.getArgument(1);
            o.setScheduledPrepStartAt(futureArrival - 30 * 60_000L);
            o.setEstimatedReadyAt(futureArrival);
            PreparationSchedule sched = new PreparationSchedule();
            sched.setOrderId(o.getId());
            return sched;
        });

        OrderCreateRequest req = new OrderCreateRequest();
        req.setOrderType(OrderType.ADVANCE_DINE_IN);
        req.setPaymentMethod(PaymentMethod.DEMO_SANDBOX);
        req.setAdvanceOrder(true);
        req.setExpectedArrivalTime(String.valueOf(futureArrival));

        Order created = orderService.placeOrder(user, req);
        assertEquals(OrderStatus.AWAITING_PAYMENT, created.getStatus());
        assertTrue(created.isAdvanceOrder());
        assertEquals(0.0, created.getPackagingFee());

        when(orderRepository.findById(created.getId())).thenReturn(Optional.of(created));
        when(paymentRepository.findPaymentByOrderId(created.getId())).thenReturn(Optional.empty());
        when(paymentRepository.savePayment(any())).thenAnswer(inv -> inv.getArgument(0));
        PaymentCreateRequest pReq = new PaymentCreateRequest();
        pReq.setOrderId(created.getId());
        pReq.setPaymentMethod(PaymentMethod.DEMO_SANDBOX);
        var pRes = paymentService.createPaymentIntent(user, pReq);
        PaymentRecord payRec = (PaymentRecord) pRes.get("payment");
        when(paymentRepository.findPaymentById(payRec.getId())).thenReturn(Optional.of(payRec));
        PaymentVerifyRequest vReq = new PaymentVerifyRequest();
        vReq.setPaymentId(payRec.getId());
        vReq.setDemoSuccess(true);
        paymentService.verifyPayment(user, vReq);

        assertEquals(OrderStatus.SCHEDULED, created.getStatus());
        assertEquals(PaymentStatus.SUCCESS, created.getPaymentStatus());

        // Customer arrives at restaurant, scans Common Table QR, selects Table 4, confirms arrival
        DineInSession session = new DineInSession();
        session.setId("din_4");
        session.setRestaurantId("rest_1");
        session.setTableId("tbl_4");
        session.setTableNumber("4");
        when(qrService.openOrResumeDineInSession(any(), any())).thenReturn(session);

        OrderArrivalRequest arrivalReq = new OrderArrivalRequest();
        arrivalReq.setTableId("tbl_4");
        arrivalReq.setRequestServing(true);
        var arrived = orderService.confirmArrivalAndAssignTable(user, created.getId(), arrivalReq);
        Order updated = (Order) arrived.get("order");
        assertTrue(updated.isArrivalConfirmed());
        assertEquals("4", updated.getTableReference());
        verify(kitchenAssistantService).announceCustomerArrival(updated);

        // Real RestaurantService validates opening hours and rejects past or out-of-hours arrival in Asia/Kolkata
        RestaurantService realRestService = new RestaurantService(restaurantRepository, menuRepository, userRepository, permissionGuard, auditService);
        Restaurant.OpeningHoursWindow dayWin = new Restaurant.OpeningHoursWindow();
        dayWin.setOpen(false);
        String todayDayName = Instant.now().atZone(ZoneId.of("Asia/Kolkata")).getDayOfWeek().name();
        rest.setOpeningHours(Map.of(todayDayName, dayWin));
        assertThrows(BadRequestException.class,
                () -> realRestService.validateArrivalTimestamp(rest, System.currentTimeMillis() + 600_000L, System.currentTimeMillis()));
    }

    @Test
    void guestTableQrOrdersWorkWithoutLoginAndEnforceRazorpaySessionScope() {
        AppProperties props = new AppProperties();
        props.setRazorpayKeyId("rzp_live_guest");
        props.setRazorpayKeySecret("guest_secret_key");
        props.setTaxRatePercent(5.0);

        CartService cartService = new CartService(cartRepository, menuRepository, restaurantService, props);
        OrderService orderService = new OrderService(
                orderRepository, cartRepository, menuRepository, userRepository,
                restaurantService, cartService, couponService, qrService,
                inventoryService, deliveryService, notificationService, permissionGuard, auditService, props,
                preparationSchedulerService, kitchenAssistantService, reservationRepository, scheduleRepository);

        PaymentService paymentService = new PaymentService(
                paymentRepository, orderRepository, notificationService, permissionGuard, auditService, props);
        paymentService.setOrderService(orderService);
        paymentService.setVendorAlertDependencies(restaurantRepository, kitchenAssistantService);
        paymentService.setRazorpayGatewayClient(new RazorpayGatewayClient(props, new ObjectMapper()) {
            @Override
            public String createOrder(String orderNumber, String foodSpotOrderId, String restaurantId, double amountInr) {
                return "order_rzp_guest_1";
            }
        });

        Restaurant rest = new Restaurant();
        rest.setId("rest_g");
        rest.setOwnerUid("owner_g");
        rest.setName("Street Chaat Stall");
        rest.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        rest.setActive(true);
        rest.getOrderingOptions().setDineInAvailable(true);

        MenuItem dosa = new MenuItem();
        dosa.setId("item_dosa");
        dosa.setName("Masala Dosa");
        dosa.setPrice(120.0);
        dosa.setFoodType(FoodType.VEG);
        dosa.setPreparationTimeMinutes(10);
        dosa.setAvailability(MenuItemAvailability.AVAILABLE);

        DineInSession session = new DineInSession();
        session.setId("din_guest_7");
        session.setRestaurantId("rest_g");
        session.setTableId("tbl_7");
        session.setTableNumber("7");
        session.setSessionStatus("ACTIVE");
        session.setExpiresAt(System.currentTimeMillis() + 3600_000L);

        when(restaurantService.getPublicById("rest_g")).thenReturn(rest);
        when(restaurantService.isAcceptingOrdersNow(rest)).thenReturn(true);
        when(menuRepository.findItemById("rest_g", "item_dosa")).thenReturn(Optional.of(dosa));
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GuestTableOrderRequest.ItemLine line = new GuestTableOrderRequest.ItemLine();
        line.setMenuItemId("item_dosa");
        line.setQuantity(2);
        GuestTableOrderRequest gReq = new GuestTableOrderRequest();
        gReq.setItems(List.of(line));
        gReq.setPaymentMethod(PaymentMethod.ONLINE_RAZORPAY);
        gReq.setPaymentChannel("GPAY");
        gReq.setIdempotencyKey("gtbl_key_1");

        // No logged-in user (optionalUser == null) places valid Table QR order
        Order created = orderService.placeGuestTableOrder(session, gReq, null);
        assertEquals("guest_din_guest_7", created.getCustomerUid());
        assertEquals(OrderStatus.AWAITING_PAYMENT, created.getStatus());
        assertEquals(240.0, created.getSubtotal());
        assertEquals(252.0, created.getTotal());
        assertEquals("7", created.getTableReference());
        assertEquals("GPAY", created.getPaymentChannel());

        // Another table's session cannot initiate or verify payment for Table 7's order
        DineInSession otherSession = new DineInSession();
        otherSession.setId("din_other_9");
        otherSession.setRestaurantId("rest_g");

        when(orderRepository.findById(created.getId())).thenReturn(Optional.of(created));
        PaymentCreateRequest pReq = new PaymentCreateRequest();
        pReq.setOrderId(created.getId());
        pReq.setPaymentMethod(PaymentMethod.ONLINE_RAZORPAY);
        pReq.setPaymentChannel("GPAY");
        assertThrows(ForbiddenException.class, () -> paymentService.createGuestSessionPaymentIntent(otherSession, pReq));

        var intent = paymentService.createGuestSessionPaymentIntent(session, pReq);
        PaymentRecord rec = (PaymentRecord) intent.get("payment");
        when(paymentRepository.findPaymentById(rec.getId())).thenReturn(Optional.of(rec));

        String sig = CryptoUtils.hmacSha256Hex("guest_secret_key", "order_rzp_guest_1|pay_rzp_gpay_9");
        PaymentVerifyRequest vReq = new PaymentVerifyRequest();
        vReq.setPaymentId(rec.getId());
        vReq.setGatewayOrderId("order_rzp_guest_1");
        vReq.setGatewayPaymentId("pay_rzp_gpay_9");
        vReq.setGatewaySignature(sig);

        assertThrows(ForbiddenException.class, () -> paymentService.verifyGuestSessionPayment(otherSession, vReq));
        PaymentRecord verified = paymentService.verifyGuestSessionPayment(session, vReq);
        assertEquals(PaymentStatus.SUCCESS, verified.getStatus());
        assertEquals(OrderStatus.PLACED, created.getStatus());
        verify(cartRepository, never()).clearCart(anyString());
        verify(kitchenAssistantService).announceNewOrder(eq(created), any());
    }

    @Test
    void directOwnerBankSettlementMasksAccountAndAttachesRazorpayRouteTransfer() {
        AppProperties props = new AppProperties();
        props.setRazorpayKeyId("rzp_live_route");
        props.setRazorpayKeySecret("route_secret_key");

        Restaurant rest = new Restaurant();
        rest.setId("rest_route");
        rest.setOwnerUid("owner_r1");
        rest.setName("Chai & Dosa Point");
        rest.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        rest.setActive(true);

        UserProfile ownerProf = new UserProfile();
        ownerProf.setUid("owner_r1");
        ownerProf.setEmail("owner@stall.in");
        ownerProf.setRoles(List.of(UserRole.RESTAURANT_OWNER));
        AuthenticatedUser owner = new AuthenticatedUser(ownerProf, true);

        UserProfile adminProf = new UserProfile();
        adminProf.setUid("admin_1");
        adminProf.setEmail("admin@foodspot.in");
        adminProf.setRoles(List.of(UserRole.PLATFORM_ADMIN));
        AuthenticatedUser admin = new AuthenticatedUser(adminProf, true);

        final RestaurantPayoutConfig[] storedCfg = {null};
        when(permissionGuard.requireRestaurantAccess(owner, "rest_route", StaffPermission.MANAGE_RESTAURANT_PROFILE)).thenReturn(rest);
        when(restaurantRepository.findById("rest_route")).thenReturn(Optional.of(rest));
        when(restaurantRepository.findPayoutConfig("rest_route")).thenAnswer(inv -> Optional.ofNullable(storedCfg[0]));
        when(restaurantRepository.savePayoutConfig(eq("rest_route"), any())).thenAnswer(inv -> {
            storedCfg[0] = inv.getArgument(1);
            return storedCfg[0];
        });
        when(restaurantRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RazorpayGatewayClient spyClient = spy(new RazorpayGatewayClient(props, new ObjectMapper()));
        PayoutSetupService payoutService = new PayoutSetupService(
                restaurantRepository, permissionGuard, spyClient, auditService, props);

        // Invalid IFSC must be rejected
        PayoutSetupRequest badIfsc = new PayoutSetupRequest();
        badIfsc.setAccountHolderName("Ramesh Kumar");
        badIfsc.setBankAccountNumber("123456789012");
        badIfsc.setIfscCode("INVALID");
        assertThrows(BadRequestException.class, () -> payoutService.saveOwnerPayoutSetup(owner, "rest_route", badIfsc));

        // Valid owner bank details stored securely & response never leaks raw bank number
        PayoutSetupRequest req = new PayoutSetupRequest();
        req.setAccountHolderName("Ramesh Kumar");
        req.setBankAccountNumber("987654321098");
        req.setIfscCode("HDFC0001234");
        req.setUpiVpa("ramesh@okicici");
        var ownerView = payoutService.saveOwnerPayoutSetup(owner, "rest_route", req);
        assertEquals("•••• 1098", ownerView.get("maskedAccountNumber"));
        assertFalse(ownerView.containsKey("bankAccountNumber"));
        assertEquals("BANK_DETAILS_SAVED", ownerView.get("payoutStatus"));

        // Admin links verified Razorpay Route account acc_RouteVendor01 with 5% fee
        var verifiedView = payoutService.adminUpdatePayoutVerification(admin, "rest_route", "acc_RouteVendor01", true, 5.0);
        assertEquals("ROUTE_ACTIVE", verifiedView.get("payoutStatus"));
        assertEquals(true, verifiedView.get("directSettlementEnabled"));

        // Payment creation routes 95% (950.00 INR = 95000 paise) directly to owner's linked account
        PaymentService paymentService = new PaymentService(
                paymentRepository, orderRepository, notificationService, permissionGuard, auditService, props);
        paymentService.setVendorAlertDependencies(restaurantRepository, kitchenAssistantService);
        final long[] capturedTransferPaise = {0L};
        final String[] capturedAcc = {null};
        paymentService.setRazorpayGatewayClient(new RazorpayGatewayClient(props, new ObjectMapper()) {
            @Override
            public String createOrder(String orderNumber, String orderId, String restaurantId, double amountInr, String linkedAccountId, long ownerTransferPaise) {
                capturedAcc[0] = linkedAccountId;
                capturedTransferPaise[0] = ownerTransferPaise;
                return "order_rzp_split_1";
            }
        });

        Order ord = new Order();
        ord.setId("ord_split_1");
        ord.setOrderNumber("FS-SPL-1");
        ord.setCustomerUid("cust_1");
        ord.setRestaurantId("rest_route");
        ord.setTotal(1000.0);
        ord.setPaymentMethod(PaymentMethod.ONLINE_RAZORPAY);
        ord.setStatus(OrderStatus.AWAITING_PAYMENT);
        when(orderRepository.findById("ord_split_1")).thenReturn(Optional.of(ord));
        when(paymentRepository.findPaymentByOrderId("ord_split_1")).thenReturn(Optional.empty());
        when(paymentRepository.savePayment(any())).thenAnswer(inv -> inv.getArgument(0));

        PaymentCreateRequest payReq = new PaymentCreateRequest();
        payReq.setOrderId("ord_split_1");
        payReq.setPaymentMethod(PaymentMethod.ONLINE_RAZORPAY);
        var payRes = paymentService.createPaymentIntent(makeCustomer("cust_1"), payReq);
        PaymentRecord rec = (PaymentRecord) payRes.get("payment");
        assertEquals("acc_RouteVendor01", capturedAcc[0]);
        assertEquals(95000L, capturedTransferPaise[0]);
        assertEquals(950.0, rec.getOwnerShareAmount());
        assertEquals(50.0, rec.getPlatformCommissionAmount());
        assertEquals("acc_RouteVendor01", rec.getSettledToAccountId());
    }

    @Test
    void nonCustomerAccountsCannotPlaceCustomerOrders() {
        AppProperties props = new AppProperties();
        CartService cartService = new CartService(cartRepository, menuRepository, restaurantService, props);
        OrderService orderService = new OrderService(
                orderRepository, cartRepository, menuRepository, userRepository,
                restaurantService, cartService, couponService, qrService,
                inventoryService, deliveryService, notificationService, permissionGuard, auditService, props,
                preparationSchedulerService, kitchenAssistantService, reservationRepository, scheduleRepository);

        OrderCreateRequest req = new OrderCreateRequest();
        req.setOrderType(OrderType.ADVANCE_DINE_IN);
        req.setPaymentMethod(PaymentMethod.ONLINE_RAZORPAY);
        req.setAdvanceOrder(true);

        for (UserRole nonCustRole : List.of(UserRole.RESTAURANT_OWNER, UserRole.KITCHEN_STAFF, UserRole.PLATFORM_ADMIN)) {
            UserProfile p = new UserProfile();
            p.setUid("uid_" + nonCustRole.name());
            p.setEmail(nonCustRole.name().toLowerCase() + "@foodspot.test");
            p.setRoles(List.of(nonCustRole));
            AuthenticatedUser nonCust = new AuthenticatedUser(p, true);
            assertThrows(ForbiddenException.class, () -> orderService.placeOrder(nonCust, req));
        }

        // Mixed [CUSTOMER, RESTAURANT_OWNER] legacy profile is also blocked from acting as customer
        UserProfile mixed = new UserProfile();
        mixed.setUid("uid_mixed");
        mixed.setRoles(List.of(UserRole.CUSTOMER, UserRole.RESTAURANT_OWNER));
        assertThrows(ForbiddenException.class, () -> orderService.placeOrder(new AuthenticatedUser(mixed, true), req));
    }

    @Test
    void ownerCanFetchUpiIdCandidatesOrGatewayVerifiedUpiFromMobileNumber() {
        AppProperties props = new AppProperties();
        UserProfile ownerProf = new UserProfile();
        ownerProf.setUid("owner_u1");
        ownerProf.setEmail("owner@stall.in");
        ownerProf.setRoles(List.of(UserRole.RESTAURANT_OWNER));
        AuthenticatedUser owner = new AuthenticatedUser(ownerProf, true);

        Restaurant rest = new Restaurant();
        rest.setId("rest_u1");
        rest.setOwnerUid("owner_u1");
        when(permissionGuard.requireRestaurantAccess(owner, "rest_u1", StaffPermission.MANAGE_RESTAURANT_PROFILE)).thenReturn(rest);

        // 1. Unconfigured gateway returns honest unverified handle candidates without faking verification
        RazorpayGatewayClient unconfiguredClient = spy(new RazorpayGatewayClient(props, new ObjectMapper()));
        PayoutSetupService serviceNoKey = new PayoutSetupService(
                restaurantRepository, permissionGuard, unconfiguredClient, auditService, props);

        UpiLookupRequest badMobile = new UpiLookupRequest();
        badMobile.setMobileNumber("12345");
        assertThrows(BadRequestException.class, () -> serviceNoKey.lookupUpiByMobile(owner, "rest_u1", badMobile));

        UpiLookupRequest phonePeReq = new UpiLookupRequest();
        phonePeReq.setMobileNumber("+91 98765-43210");
        phonePeReq.setPreferredApp("PHONEPE");
        var unverifiedRes = serviceNoKey.lookupUpiByMobile(owner, "rest_u1", phonePeReq);
        assertEquals("9876543210", unverifiedRes.get("mobileNumber"));
        assertEquals(false, unverifiedRes.get("verified"));
        assertEquals("9876543210@ybl", unverifiedRes.get("resolvedVpa"));
        assertEquals("CANDIDATE_HANDLES_ONLY", unverifiedRes.get("source"));

        // 2. Configured Razorpay gateway resolves verified NPCI VPA + registered bank holder name
        AppProperties liveProps = new AppProperties();
        liveProps.setRazorpayKeyId("rzp_live_key");
        liveProps.setRazorpayKeySecret("rzp_live_sec");
        RazorpayGatewayClient mockedClient = new RazorpayGatewayClient(liveProps, new ObjectMapper()) {
            @Override
            public Optional<VpaValidationResult> validateUpiVpa(String vpa) {
                if ("9876543210@okicici".equals(vpa)) {
                    return Optional.of(new VpaValidationResult("9876543210@okicici", true, "RAMESH KUMAR"));
                }
                return Optional.empty();
            }
        };
        PayoutSetupService serviceWithKey = new PayoutSetupService(
                restaurantRepository, permissionGuard, mockedClient, auditService, liveProps);

        UpiLookupRequest gpayReq = new UpiLookupRequest();
        gpayReq.setMobileNumber("09876543210");
        gpayReq.setPreferredApp("GPAY");
        var verifiedRes = serviceWithKey.lookupUpiByMobile(owner, "rest_u1", gpayReq);
        assertEquals(true, verifiedRes.get("verified"));
        assertEquals("9876543210@okicici", verifiedRes.get("resolvedVpa"));
        assertEquals("RAMESH KUMAR", verifiedRes.get("customerName"));
        assertEquals("RAZORPAY_NPCI_VPA_LOOKUP", verifiedRes.get("source"));
    }

    @Test
    void paymentServiceFollowsDynamicAdminToggleOverStaleEnvDemoFlag() {
        PlatformConfigRepository cfgRepo = mock(PlatformConfigRepository.class);
        PlatformSettings settings = new PlatformSettings();
        settings.setDemoPaymentsEnabled(false);
        when(cfgRepo.getSettings()).thenReturn(Optional.of(settings));

        // Even if env flag was left true, runtime settings OFF enforces live Razorpay & blocks DEMO_SANDBOX
        AppProperties props = new AppProperties();
        props.setDemoPaymentEnabled(true);
        props.setRazorpayKeyId("rzp_live_1");
        props.setRazorpayKeySecret("rzp_sec_1");

        assertFalse(PaymentModePolicy.isDemoModeEnabled(props, cfgRepo));
        assertEquals("RAZORPAY", PaymentModePolicy.resolvePublicProvider(props, cfgRepo));

        PaymentService paymentService = new PaymentService(
                paymentRepository, orderRepository, notificationService, permissionGuard, auditService, props);
        paymentService.setPlatformConfigRepository(cfgRepo);

        Order ord = new Order();
        ord.setId("ord_dyn_1");
        ord.setCustomerUid("cust_1");
        ord.setRestaurantId("rest_1");
        ord.setTotal(150.0);
        ord.setStatus(OrderStatus.AWAITING_PAYMENT);
        when(orderRepository.findById("ord_dyn_1")).thenReturn(Optional.of(ord));

        PaymentCreateRequest demoReq = new PaymentCreateRequest();
        demoReq.setOrderId("ord_dyn_1");
        demoReq.setPaymentMethod(PaymentMethod.DEMO_SANDBOX);
        assertThrows(BadRequestException.class, () -> paymentService.createPaymentIntent(makeCustomer("cust_1"), demoReq));

        // Once Admin toggles Demo ON with password, PaymentModePolicy dynamically switches provider to DEMO_SANDBOX
        settings.setDemoPaymentsEnabled(true);
        assertTrue(PaymentModePolicy.isDemoModeEnabled(props, cfgRepo));
        assertEquals("DEMO_SANDBOX", PaymentModePolicy.resolvePublicProvider(props, cfgRepo));
    }

    @Test
    void usesDishCookingDurationInsteadOfOverridingWithLargerRestaurantDefault() {
        AppProperties props = new AppProperties();
        props.setTaxRatePercent(5.0);
        props.setRazorpayKeyId("rzp_test_prep");
        props.setRazorpayKeySecret("rzp_sec_prep");

        CartService cartService = new CartService(cartRepository, menuRepository, restaurantService, props);
        OrderService orderService = new OrderService(
                orderRepository, cartRepository, menuRepository, userRepository,
                restaurantService, cartService, couponService, qrService,
                inventoryService, deliveryService, notificationService, permissionGuard, auditService, props,
                preparationSchedulerService, kitchenAssistantService, reservationRepository, scheduleRepository);

        AuthenticatedUser cust = makeCustomer("cust_prep");
        Cart header = new Cart();
        header.setUid("cust_prep");
        header.setRestaurantId("rest_prep");
        CartItem ci = new CartItem();
        ci.setId("ci_fr");
        ci.setMenuItemId("item_fried_rice");
        ci.setMenuItemName("Fried Rice");
        ci.setQuantity(1);

        Restaurant rest = new Restaurant();
        rest.setId("rest_prep");
        rest.setOwnerUid("owner_1");
        rest.setTimezone("Asia/Kolkata");
        rest.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        rest.setActive(true);
        rest.getDeliverySettings().setEstimatedPreparationMinutes(30);

        MenuItem friedRice = new MenuItem();
        friedRice.setId("item_fried_rice");
        friedRice.setName("Fried Rice");
        friedRice.setPrice(60.0);
        friedRice.setPreparationTimeMinutes(15);
        friedRice.setFoodType(FoodType.VEG);
        friedRice.setAvailability(MenuItemAvailability.AVAILABLE);

        long futureArrival = System.currentTimeMillis() + 60 * 60_000L;
        when(cartRepository.findCartHeader("cust_prep")).thenReturn(Optional.of(header));
        when(cartRepository.findCartItems("cust_prep")).thenReturn(List.of(ci));
        when(restaurantService.getPublicById("rest_prep")).thenReturn(rest);
        when(restaurantService.isAcceptingOrdersNow(rest)).thenReturn(true);
        when(restaurantService.resolveZone(rest)).thenReturn(ZoneId.of("Asia/Kolkata"));
        when(menuRepository.findItemById("rest_prep", "item_fried_rice")).thenReturn(Optional.of(friedRice));
        when(couponService.validateAndComputeDiscount("rest_prep", null, "cust_prep", 60.0))
                .thenReturn(new CouponService.CouponValidationResult(null, 0.0));

        OrderCreateRequest req = new OrderCreateRequest();
        req.setOrderType(OrderType.ADVANCE_DINE_IN);
        req.setPaymentMethod(PaymentMethod.ONLINE_RAZORPAY);
        req.setAdvanceOrder(true);
        req.setExpectedArrivalTime(String.valueOf(futureArrival));

        Order created = orderService.placeOrder(cust, req);
        assertEquals(15, created.getEstimatedPreparationTimeMinutes());
        assertEquals(futureArrival - 15 * 60_000L, created.getScheduledPrepStartAt());
    }

    @Test
    void supportsZeroMinuteReadyToServeDishesAndOwnerRefundedOrderHistory() {
        AppProperties props = new AppProperties();
        props.setTaxRatePercent(5.0);
        props.setRazorpayKeyId("rzp_test_z");
        props.setRazorpayKeySecret("rzp_sec_z");
        CartService cartService = new CartService(cartRepository, menuRepository, restaurantService, props);
        OrderService orderService = new OrderService(
                orderRepository, cartRepository, menuRepository, userRepository,
                restaurantService, cartService, couponService, qrService,
                inventoryService, deliveryService, notificationService, permissionGuard, auditService, props,
                preparationSchedulerService, kitchenAssistantService, reservationRepository, scheduleRepository);

        AuthenticatedUser cust = makeCustomer("cust_z");
        Cart header = new Cart();
        header.setUid("cust_z");
        header.setRestaurantId("rest_z");

        CartItem ci = new CartItem();
        ci.setId("ci_z");
        ci.setMenuItemId("item_snack");
        ci.setMenuItemName("Packaged Lassi");
        ci.setQuantity(1);

        Restaurant rest = new Restaurant();
        rest.setId("rest_z");
        rest.setOwnerUid("owner_z");
        rest.setName("Quick Snacks");
        rest.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        rest.setActive(true);
        rest.getDeliverySettings().setEstimatedPreparationMinutes(30);

        MenuItem snack = new MenuItem();
        snack.setId("item_snack");
        snack.setName("Packaged Lassi");
        snack.setPrice(40.0);
        snack.setPreparationTimeMinutes(0);
        snack.setFoodType(FoodType.VEG);
        snack.setAvailability(MenuItemAvailability.AVAILABLE);

        when(cartRepository.findCartHeader("cust_z")).thenReturn(Optional.of(header));
        when(cartRepository.findCartItems("cust_z")).thenReturn(List.of(ci));
        when(restaurantService.getPublicById("rest_z")).thenReturn(rest);
        when(restaurantService.isAcceptingOrdersNow(rest)).thenReturn(true);
        when(menuRepository.findItemById("rest_z", "item_snack")).thenReturn(Optional.of(snack));
        when(couponService.validateAndComputeDiscount("rest_z", null, "cust_z", 40.0))
                .thenReturn(new CouponService.CouponValidationResult(null, 0.0));
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        OrderCreateRequest req = new OrderCreateRequest();
        req.setOrderType(OrderType.TAKEAWAY);
        req.setPaymentMethod(PaymentMethod.ONLINE_RAZORPAY);

        Order created = orderService.placeOrder(cust, req);
        assertEquals(0, created.getEstimatedPreparationTimeMinutes());
        assertEquals(0, created.getItemsSnapshot().get(0).getPreparationTimeMinutes());

        // Refunded cancelled orders remain visible in owner restaurant order list
        created.setStatus(OrderStatus.CANCELLED);
        created.setPaymentStatus(PaymentStatus.REFUNDED);
        UserProfile ownerProf = new UserProfile();
        ownerProf.setUid("owner_z");
        ownerProf.setRoles(List.of(UserRole.RESTAURANT_OWNER));
        AuthenticatedUser owner = new AuthenticatedUser(ownerProf, true);
        when(permissionGuard.hasRestaurantAccess(owner, "rest_z", StaffPermission.MANAGE_ORDERS)).thenReturn(true);
        when(orderRepository.findByRestaurantId("rest_z")).thenReturn(List.of(created));

        List<Order> visible = orderService.listRestaurantOrders(owner, "rest_z");
        assertEquals(1, visible.size());
        assertEquals(PaymentStatus.REFUNDED, visible.get(0).getPaymentStatus());
    }
}
