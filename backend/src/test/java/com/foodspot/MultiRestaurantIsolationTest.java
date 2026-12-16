package com.foodspot;

import com.foodspot.config.AppProperties;
import com.foodspot.config.FirebaseConfig;
import com.foodspot.dto.DineInSessionRequest;
import com.foodspot.dto.OrderCreateRequest;
import com.foodspot.exception.BadRequestException;
import com.foodspot.exception.ForbiddenException;
import com.foodspot.model.*;
import com.foodspot.qr.QrCodeGenerator;
import com.foodspot.repository.*;
import com.foodspot.security.AuthenticatedUser;
import com.foodspot.security.PermissionGuard;
import com.foodspot.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Verifies complete multi-restaurant data isolation across two independent sample restaurants
 * (Spice Garden rest_alpha & Chai Street Corner rest_beta):
 * menus, prices, availability, tables, common QR codes, orders (website + WhatsApp),
 * advance schedules, reservations, payment records, and restaurant-specific WhatsApp links.
 */
@ExtendWith(MockitoExtension.class)
class MultiRestaurantIsolationTest {

    @Mock private RestaurantRepository restaurantRepository;
    @Mock private MenuRepository menuRepository;
    @Mock private TableRepository tableRepository;
    @Mock private DineInSessionRepository sessionRepository;
    @Mock private QrRepository qrRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private CartRepository cartRepository;
    @Mock private ReservationRepository reservationRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private UserRepository userRepository;
    @Mock private CouponRepository couponRepository;
    @Mock private InventoryRepository inventoryRepository;
    @Mock private DeliveryRepository deliveryRepository;
    @Mock private NotificationRepository notificationRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private WhatsAppSessionRepository whatsAppSessionRepository;
    @Mock private PreparationScheduleRepository scheduleRepository;
    @Mock private KitchenAnnouncementRepository announcementRepository;
    @Mock private FirebaseConfig firebaseConfig;

    private Restaurant alpha;
    private Restaurant beta;
    private MenuItem alphaDosa;
    private MenuItem betaDosa;
    private RestaurantTable alphaTable1;
    private RestaurantTable betaTable1;
    private AuthenticatedUser ownerAlpha;
    private AuthenticatedUser ownerBeta;
    private AuthenticatedUser customer;

    private PermissionGuard guard;
    private RestaurantService restaurantService;
    private MenuService menuService;
    private QrService qrService;
    private OrderService orderService;
    private PaymentService paymentService;
    private TableReservationService reservationService;
    private PreparationSchedulerService schedulerService;
    private KitchenAssistantService kitchenAssistantService;
    private WhatsAppChatbotService whatsAppService;

    private final Map<String, Order> savedOrders = new LinkedHashMap<>();
    private final Map<String, PaymentRecord> savedPayments = new LinkedHashMap<>();
    private final Map<String, WhatsAppSession> waSessions = new LinkedHashMap<>();

    @BeforeEach
    void setup() {
        AppProperties props = new AppProperties();
        props.setFrontendPublicUrl("https://food-spot.web.app");
        props.setWhatsappBusinessNumber("+919000012345");
        props.setDemoPaymentEnabled(true);
        props.setTaxRatePercent(5.0);

        guard = new PermissionGuard(restaurantRepository);
        AuditService auditService = new AuditService(auditLogRepository);
        NotificationService notificationService = new NotificationService(notificationRepository, userRepository, firebaseConfig, props);
        restaurantService = new RestaurantService(restaurantRepository, menuRepository, userRepository, guard, auditService);
        menuService = new MenuService(menuRepository, restaurantService, guard);
        qrService = new QrService(qrRepository, restaurantRepository, tableRepository, sessionRepository, guard, new QrCodeGenerator(), props);
        schedulerService = new PreparationSchedulerService(scheduleRepository, orderRepository);
        kitchenAssistantService = new KitchenAssistantService(
                announcementRepository, scheduleRepository, orderRepository, restaurantRepository, notificationService, guard, firebaseConfig);
        CartService cartService = new CartService(cartRepository, menuRepository, restaurantService, props);
        CouponService couponService = new CouponService(couponRepository, orderRepository, guard);
        InventoryService inventoryService = new InventoryService(inventoryRepository, menuRepository, orderRepository, guard);
        DeliveryService deliveryService = new DeliveryService(deliveryRepository, userRepository, orderRepository, notificationService, guard);
        orderService = new OrderService(
                orderRepository, cartRepository, menuRepository, userRepository,
                restaurantService, cartService, couponService, qrService,
                inventoryService, deliveryService, notificationService, guard, auditService, props,
                schedulerService, kitchenAssistantService, reservationRepository, scheduleRepository);
        paymentService = new PaymentService(paymentRepository, orderRepository, notificationService, guard, auditService, props);
        paymentService.setVendorAlertDependencies(restaurantRepository, kitchenAssistantService);
        paymentService.setOrderService(orderService);
        reservationService = new TableReservationService(tableRepository, reservationRepository, restaurantService, notificationService, guard);
        whatsAppService = new WhatsAppChatbotService(
                restaurantRepository, menuRepository, orderRepository, reservationRepository, tableRepository,
                userRepository, whatsAppSessionRepository, restaurantService, reservationService,
                schedulerService, kitchenAssistantService, notificationService, props);
        whatsAppService.setPaymentRepository(paymentRepository);

        alpha = new Restaurant();
        alpha.setId("rest_alpha");
        alpha.setOwnerUid("owner_alpha");
        alpha.setName("Spice Garden");
        alpha.setSlug("spice-garden");
        alpha.setVendorType(VendorType.RESTAURANT);
        alpha.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        alpha.setActive(true);
        alpha.setKitchenConcurrentCapacity(3);

        beta = new Restaurant();
        beta.setId("rest_beta");
        beta.setOwnerUid("owner_beta");
        beta.setName("Chai Street Corner");
        beta.setSlug("chai-street-corner");
        beta.setVendorType(VendorType.STREET_FOOD_VENDOR);
        beta.setApprovalStatus(RestaurantApprovalStatus.APPROVED);
        beta.setActive(true);
        beta.setKitchenConcurrentCapacity(1);

        alphaDosa = new MenuItem();
        alphaDosa.setId("item_alpha_dosa");
        alphaDosa.setRestaurantId("rest_alpha");
        alphaDosa.setName("Masala Dosa");
        alphaDosa.setPrice(140.0);
        alphaDosa.setPreparationTimeMinutes(10);
        alphaDosa.setAvailability(MenuItemAvailability.AVAILABLE);

        betaDosa = new MenuItem();
        betaDosa.setId("item_beta_dosa");
        betaDosa.setRestaurantId("rest_beta");
        betaDosa.setName("Masala Dosa");
        betaDosa.setPrice(75.0);
        betaDosa.setPreparationTimeMinutes(8);
        betaDosa.setAvailability(MenuItemAvailability.SOLD_OUT);

        alphaTable1 = new RestaurantTable();
        alphaTable1.setId("tbl_a1");
        alphaTable1.setRestaurantId("rest_alpha");
        alphaTable1.setTableNumber("1");
        alphaTable1.setCapacity(4);
        alphaTable1.setStatus(TableStatus.AVAILABLE);

        betaTable1 = new RestaurantTable();
        betaTable1.setId("tbl_b1");
        betaTable1.setRestaurantId("rest_beta");
        betaTable1.setTableNumber("1");
        betaTable1.setCapacity(2);
        betaTable1.setStatus(TableStatus.AVAILABLE);

        ownerAlpha = authUser("owner_alpha", "Alpha Owner", "+919111111111", UserRole.RESTAURANT_OWNER);
        ownerBeta = authUser("owner_beta", "Beta Owner", "+919222222222", UserRole.RESTAURANT_OWNER);
        customer = authUser("cust_1", "Riya Customer", "+919876543210", UserRole.CUSTOMER);

        lenient().when(restaurantRepository.findAll()).thenReturn(List.of(alpha, beta));
        lenient().when(restaurantRepository.findById("rest_alpha")).thenReturn(Optional.of(alpha));
        lenient().when(restaurantRepository.findById("rest_beta")).thenReturn(Optional.of(beta));
        lenient().when(restaurantRepository.findStaff(any(), any())).thenReturn(Optional.empty());
        lenient().when(restaurantRepository.findAllStaff(any())).thenReturn(List.of());

        lenient().when(menuRepository.findItems("rest_alpha")).thenReturn(List.of(alphaDosa));
        lenient().when(menuRepository.findItems("rest_beta")).thenReturn(List.of(betaDosa));
        lenient().when(menuRepository.findItemById("rest_alpha", "item_alpha_dosa")).thenReturn(Optional.of(alphaDosa));
        lenient().when(menuRepository.findItemById("rest_beta", "item_beta_dosa")).thenReturn(Optional.of(betaDosa));
        lenient().when(menuRepository.findCategories(any())).thenReturn(List.of());

        lenient().when(tableRepository.findByRestaurantId("rest_alpha")).thenReturn(List.of(alphaTable1));
        lenient().when(tableRepository.findByRestaurantId("rest_beta")).thenReturn(List.of(betaTable1));
        lenient().when(tableRepository.findById("rest_alpha", "tbl_a1")).thenReturn(Optional.of(alphaTable1));
        lenient().when(tableRepository.findById("rest_beta", "tbl_b1")).thenReturn(Optional.of(betaTable1));
        lenient().when(tableRepository.findById("rest_alpha", "tbl_b1")).thenReturn(Optional.empty());

        lenient().when(orderRepository.save(any())).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            savedOrders.put(o.getId(), o);
            return o;
        });
        lenient().when(orderRepository.findById(any())).thenAnswer(inv -> Optional.ofNullable(savedOrders.get(inv.getArgument(0))));
        lenient().when(orderRepository.findByRestaurantId("rest_alpha")).thenAnswer(inv ->
                savedOrders.values().stream().filter(o -> "rest_alpha".equals(o.getRestaurantId())).toList());
        lenient().when(orderRepository.findByRestaurantId("rest_beta")).thenAnswer(inv ->
                savedOrders.values().stream().filter(o -> "rest_beta".equals(o.getRestaurantId())).toList());

        lenient().when(paymentRepository.savePayment(any())).thenAnswer(inv -> {
            PaymentRecord p = inv.getArgument(0);
            savedPayments.put(p.getId(), p);
            return p;
        });
        lenient().when(paymentRepository.findPaymentById(any())).thenAnswer(inv -> Optional.ofNullable(savedPayments.get(inv.getArgument(0))));
        lenient().when(paymentRepository.findPaymentByOrderId(any())).thenAnswer(inv -> savedPayments.values().stream()
                .filter(p -> inv.getArgument(0).equals(p.getOrderId())).findFirst());
        lenient().when(scheduleRepository.findByOrderId(any())).thenReturn(Optional.empty());
        lenient().when(scheduleRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(announcementRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(paymentRepository.findPaymentsByRestaurantId("rest_alpha")).thenAnswer(inv ->
                savedPayments.values().stream().filter(p -> "rest_alpha".equals(p.getRestaurantId())).toList());
        lenient().when(paymentRepository.findPaymentsByRestaurantId("rest_beta")).thenAnswer(inv ->
                savedPayments.values().stream().filter(p -> "rest_beta".equals(p.getRestaurantId())).toList());

        lenient().when(whatsAppSessionRepository.findByPhone(any())).thenAnswer(inv ->
                Optional.ofNullable(waSessions.get(inv.getArgument(0))));
        lenient().when(whatsAppSessionRepository.save(any())).thenAnswer(inv -> {
            WhatsAppSession s = inv.getArgument(0);
            waSessions.put(s.getPhoneNumber(), s);
            return s;
        });
        lenient().when(userRepository.findByPhone("+919876543210")).thenReturn(Optional.of(customer.getProfile()));
    }

    @Test
    void whatsappDeepLinksUseSingleCommonNumberWithUniqueRestaurantIdsAndIsolateSessions() {
        String linkAlpha = whatsAppService.buildRestaurantWhatsAppLink(alpha);
        String linkBeta = whatsAppService.buildRestaurantWhatsAppLink(beta);

        // Same common FoodSpot WhatsApp Business number
        assertTrue(linkAlpha.startsWith("https://wa.me/919000012345?text="));
        assertTrue(linkBeta.startsWith("https://wa.me/919000012345?text="));
        // Unique restaurant ID embedded in each link
        assertTrue(linkAlpha.contains("RESTAURANT%3Arest_alpha"));
        assertTrue(linkBeta.contains("RESTAURANT%3Arest_beta"));

        // Customer opens Restaurant Alpha's link -> sees INR 140 AVAILABLE Masala Dosa
        String greetAlpha = whatsAppService.processIncomingMessage("+919876543210", "Hi FoodSpot, open menu for RESTAURANT:rest_alpha");
        assertTrue(greetAlpha.contains("Spice Garden"));
        assertTrue(greetAlpha.contains("140.00"));

        String draftAlpha = whatsAppService.processIncomingMessage("+919876543210", "order 2 Masala Dosa");
        assertTrue(draftAlpha.contains("Spice Garden"));

        // Customer switches to Restaurant Beta's link -> draft from Alpha is cleared & Beta's SOLD_OUT status is isolated!
        String greetBeta = whatsAppService.processIncomingMessage("+919876543210", "Hi FoodSpot, open menu for RESTAURANT:rest_beta");
        assertTrue(greetBeta.contains("Chai Street Corner"));

        String availBeta = whatsAppService.processIncomingMessage("+919876543210", "Is Masala Dosa available?");
        assertTrue(availBeta.contains("sold out"), "Beta's Masala Dosa should be reported sold out, not mixed with Alpha's available item");
        assertFalse(availBeta.contains("Spice Garden"));

        String cartAfterSwitch = whatsAppService.processIncomingMessage("+919876543210", "cart");
        assertTrue(cartAfterSwitch.contains("empty"), "Draft cart from Alpha must not carry over to Beta");
    }

    @Test
    void websiteAndWhatsappOrdersShareDashboardPerRestaurantWithoutMixingBetweenRestaurants() {
        // 1. WhatsApp order at Restaurant Alpha + verify payment
        whatsAppService.processIncomingMessage("+919876543210", "RESTAURANT:rest_alpha");
        whatsAppService.processIncomingMessage("+919876543210", "order 1 Masala Dosa table 1");
        String waConfirm = whatsAppService.processIncomingMessage("+919876543210", "confirm order pay online");
        assertTrue(waConfirm.contains("Order Created (Awaiting Payment)"));
        Order waOrd = savedOrders.values().stream().filter(o -> o.getSource() == OrderSource.WHATSAPP).findFirst().orElseThrow();
        PaymentRecord waPay = savedPayments.values().stream().filter(p -> p.getOrderId().equals(waOrd.getId())).findFirst().orElseThrow();
        com.foodspot.dto.PaymentVerifyRequest waVerify = new com.foodspot.dto.PaymentVerifyRequest();
        waVerify.setPaymentId(waPay.getId());
        waVerify.setDemoSuccess(true);
        paymentService.verifyPayment(customer, waVerify);

        // 2. Website order at Restaurant Alpha + verify payment
        Cart header = new Cart();
        header.setUid("cust_1");
        header.setRestaurantId("rest_alpha");
        CartItem ci = new CartItem();
        ci.setId("ci_1");
        ci.setMenuItemId("item_alpha_dosa");
        ci.setMenuItemName("Masala Dosa");
        ci.setQuantity(2);
        when(cartRepository.findCartHeader("cust_1")).thenReturn(Optional.of(header));
        when(cartRepository.findCartItems("cust_1")).thenReturn(List.of(ci));
        when(sessionRepository.findByRestaurantId("rest_alpha")).thenReturn(List.of());
        when(sessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(scheduleRepository.findByOrderId(any())).thenReturn(Optional.empty());
        when(scheduleRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(announcementRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        OrderCreateRequest webReq = new OrderCreateRequest();
        webReq.setOrderType(OrderType.DINE_IN);
        webReq.setTableId("tbl_a1");
        webReq.setPaymentMethod(PaymentMethod.DEMO_SANDBOX);
        Order webOrder = orderService.placeOrder(customer, webReq);
        assertEquals("rest_alpha", webOrder.getRestaurantId());
        assertEquals(OrderStatus.AWAITING_PAYMENT, webOrder.getStatus());

        com.foodspot.dto.PaymentCreateRequest webPayReq = new com.foodspot.dto.PaymentCreateRequest();
        webPayReq.setOrderId(webOrder.getId());
        webPayReq.setPaymentMethod(PaymentMethod.DEMO_SANDBOX);
        var webPayInit = paymentService.createPaymentIntent(customer, webPayReq);
        com.foodspot.dto.PaymentVerifyRequest webVerify = new com.foodspot.dto.PaymentVerifyRequest();
        webVerify.setPaymentId(((PaymentRecord) webPayInit.get("payment")).getId());
        webVerify.setDemoSuccess(true);
        paymentService.verifyPayment(customer, webVerify);

        // Both WhatsApp + Website paid orders appear in Alpha's owner dashboard
        List<Order> alphaOrders = orderService.listRestaurantOrders(ownerAlpha, "rest_alpha");
        assertEquals(2, alphaOrders.size());
        assertTrue(alphaOrders.stream().anyMatch(o -> o.getSource() == OrderSource.WHATSAPP));
        assertTrue(alphaOrders.stream().anyMatch(o -> o.getSource() == OrderSource.RESTAURANT_QR));

        // Beta's owner sees ZERO orders and CANNOT read Alpha's orders, payments, or tables
        List<Order> betaOrders = orderService.listRestaurantOrders(ownerBeta, "rest_beta");
        assertTrue(betaOrders.isEmpty());
        assertThrows(ForbiddenException.class, () -> orderService.listRestaurantOrders(ownerBeta, "rest_alpha"));
        assertThrows(ForbiddenException.class, () -> paymentService.listRestaurantPayments(ownerBeta, "rest_alpha"));
        assertThrows(ForbiddenException.class, () -> reservationService.listTables(ownerBeta, "rest_alpha"));

        // Alpha's payments stay isolated from Beta's payments
        assertEquals(2, paymentService.listRestaurantPayments(ownerAlpha, "rest_alpha").size());
        assertTrue(paymentService.listRestaurantPayments(ownerBeta, "rest_beta").isEmpty());

        // Common QR from Alpha cannot open a table belonging to Beta
        QrCodeRecord alphaQr = new QrCodeRecord();
        alphaQr.setToken("qr_alpha");
        alphaQr.setType("RESTAURANT");
        alphaQr.setRestaurantId("rest_alpha");
        alphaQr.setActive(true);
        when(qrRepository.findByToken("qr_alpha")).thenReturn(Optional.of(alphaQr));

        DineInSessionRequest crossTableReq = new DineInSessionRequest();
        crossTableReq.setQrToken("qr_alpha");
        crossTableReq.setTableId("tbl_b1");
        assertThrows(BadRequestException.class, () -> qrService.openOrResumeDineInSession(crossTableReq, customer));

        // Menus remain strictly isolated per restaurant
        Map<String, Object> alphaMenu = menuService.getPublicMenu("rest_alpha");
        Map<String, Object> betaMenu = menuService.getPublicMenu("rest_beta");
        assertEquals(140.0, ((List<MenuItem>) alphaMenu.get("items")).get(0).getPrice());
        assertEquals(75.0, ((List<MenuItem>) betaMenu.get("items")).get(0).getPrice());
    }

    private AuthenticatedUser authUser(String uid, String name, String phone, UserRole role) {
        UserProfile p = new UserProfile();
        p.setUid(uid);
        p.setFullName(name);
        p.setEmail(uid + "@foodspot.test");
        p.setPhone(phone);
        p.setRoles(List.of(role));
        p.setAccountStatus(AccountStatus.ACTIVE);
        return new AuthenticatedUser(p, true);
    }
}
